package com.example.taskapi.service;

import com.example.taskapi.domain.Project;
import com.example.taskapi.domain.Task;
import com.example.taskapi.domain.TaskStatus;
import com.example.taskapi.domain.User;
import com.example.taskapi.dto.CreateTaskRequest;
import com.example.taskapi.dto.UpdateTaskRequest;
import com.example.taskapi.exception.InvalidReferenceException;
import com.example.taskapi.exception.ResourceNotFoundException;
import com.example.taskapi.repository.ProjectRepository;
import com.example.taskapi.repository.TaskRepository;
import com.example.taskapi.repository.UserRepository;
import com.example.taskapi.security.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tasks of the current organization. Besides the task itself, its project and assignee are checked
 * against the tenant: the database would reject a cross-tenant reference too, but only as a 500.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaskService {

	private final TaskRepository taskRepository;
	private final ProjectRepository projectRepository;
	private final UserRepository userRepository;

	/**
	 * @throws ResourceNotFoundException if the project (from the URL) isn't in the caller's organization
	 * @throws InvalidReferenceException if the assignee (from the body) isn't in the caller's organization
	 */
	@Transactional
	public Task create(UUID projectId, CreateTaskRequest request) {
		UUID organizationId = TenantContext.get();
		Project project = projectRepository.findByIdAndOrganizationId(projectId, organizationId)
				.orElseThrow(() -> new ResourceNotFoundException("Project", projectId));

		Task task = new Task();
		task.setOrganizationId(organizationId);
		task.setProject(project);
		task.setTitle(request.title().trim());
		task.setDescription(request.description());
		task.setStatus(TaskStatus.TODO);
		task.setAssignee(findAssignee(request.assigneeId(), organizationId));
		return taskRepository.save(task);
	}

	/** Checks the project first, so another tenant's project gives 404 rather than an empty page. */
	public Page<Task> findAllByProject(UUID projectId, Pageable pageable) {
		UUID organizationId = TenantContext.get();
		if (!projectRepository.existsByIdAndOrganizationId(projectId, organizationId)) {
			throw new ResourceNotFoundException("Project", projectId);
		}
		return taskRepository.findAllByProjectIdAndOrganizationId(projectId, organizationId, pageable);
	}

	public Task findById(UUID id) {
		return getOwned(id);
	}

	/** Full replacement; covers the plan's updateStatus as well. A null assigneeId unassigns the task. */
	@Transactional
	public Task update(UUID id, UpdateTaskRequest request) {
		Task task = getOwned(id);
		// Validate before modifying, so a rejected request leaves the task untouched
		User assignee = findAssignee(request.assigneeId(), task.getOrganizationId());
		task.setTitle(request.title().trim());
		task.setDescription(request.description());
		task.setStatus(request.status());
		task.setAssignee(assignee);
		return task;
	}

	@Transactional
	public void delete(UUID id) {
		taskRepository.delete(getOwned(id));
	}

	private Task getOwned(UUID id) {
		return taskRepository.findByIdAndOrganizationId(id, TenantContext.get())
				.orElseThrow(() -> new ResourceNotFoundException("Task", id));
	}

	/** Null in, null out (unassigned). Same message for "no such user" and "other tenant's user". */
	private User findAssignee(UUID assigneeId, UUID organizationId) {
		if (assigneeId == null) {
			return null;
		}
		return userRepository.findByIdAndOrganizationId(assigneeId, organizationId)
				.orElseThrow(() -> new InvalidReferenceException(
						"Assignee [" + assigneeId + "] is not a user of your organization"));
	}

}

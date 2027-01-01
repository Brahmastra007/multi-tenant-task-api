package com.example.taskapi.controller;

import com.example.taskapi.dto.CreateTaskRequest;
import com.example.taskapi.dto.PaginatedResponse;
import com.example.taskapi.dto.TaskResponse;
import com.example.taskapi.dto.UpdateTaskRequest;
import com.example.taskapi.mapper.TaskMapper;
import com.example.taskapi.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tasks of the caller's organization. Listing and creating happen under a project
 * (/api/projects/{projectId}/tasks); a single task is addressed by its own id (/api/tasks/{id}).
 */
@Tag(name = "Tasks", description = "Tasks of your organization's projects. Another organization's task or project is a 404.")
@ApiResponse(responseCode = "401", description = "Missing or invalid access token")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TaskController {

	private static final List<String> SORT_FIELDS = List.of("title", "status", "createdAt", "updatedAt");

	private final TaskService taskService;
	private final TaskMapper taskMapper;

	@Operation(summary = "List a project's tasks",
			description = "Newest first by default. Sortable by title, status (alphabetical), createdAt, updatedAt.")
	@ApiResponse(responseCode = "200", description = "One page of tasks")
	@ApiResponse(responseCode = "400", description = "Unknown sort field")
	@ApiResponse(responseCode = "404", description = "Project not found")
	@GetMapping("/projects/{projectId}/tasks")
	public PaginatedResponse<TaskResponse> listByProject(@PathVariable UUID projectId,
			@ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
			Pageable pageable) {
		return PaginatedResponse.from(
				taskService.findAllByProject(projectId, SortFields.allowOnly(pageable, SORT_FIELDS)),
				taskMapper::toResponse);
	}

	@Operation(summary = "Create a task in a project", description = "New tasks start as TODO.")
	@ApiResponse(responseCode = "400", description = "Invalid request body, or the assignee isn't in your organization")
	@ApiResponse(responseCode = "404", description = "Project not found")
	@PostMapping("/projects/{projectId}/tasks")
	@ResponseStatus(HttpStatus.CREATED)
	public TaskResponse create(@PathVariable UUID projectId, @Valid @RequestBody CreateTaskRequest request) {
		return taskMapper.toResponse(taskService.create(projectId, request));
	}

	@Operation(summary = "Get a task")
	@ApiResponse(responseCode = "200", description = "The task")
	@ApiResponse(responseCode = "404", description = "Task not found")
	@GetMapping("/tasks/{id}")
	public TaskResponse get(@PathVariable UUID id) {
		return taskMapper.toResponse(taskService.findById(id));
	}

	@Operation(summary = "Replace a task", description = "Full replacement, including status; a null assigneeId unassigns.")
	@ApiResponse(responseCode = "200", description = "The updated task")
	@ApiResponse(responseCode = "400", description = "Invalid request body, or the assignee isn't in your organization")
	@ApiResponse(responseCode = "404", description = "Task not found")
	@PutMapping("/tasks/{id}")
	public TaskResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateTaskRequest request) {
		return taskMapper.toResponse(taskService.update(id, request));
	}

	@Operation(summary = "Delete a task", description = "Requires ADMIN or MANAGER.")
	@ApiResponse(responseCode = "403", description = "Role is USER")
	@ApiResponse(responseCode = "404", description = "Task not found")
	@DeleteMapping("/tasks/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id) {
		taskService.delete(id);
	}

}

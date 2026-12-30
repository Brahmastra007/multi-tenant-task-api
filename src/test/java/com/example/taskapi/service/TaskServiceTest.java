package com.example.taskapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.taskapi.domain.Project;
import com.example.taskapi.domain.Role;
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
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

/** Unit tests, including the cross-tenant project and assignee checks. */
@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

	private static final UUID ORG_A = UUID.randomUUID();
	private static final UUID ORG_B = UUID.randomUUID();

	@Mock
	private TaskRepository taskRepository;

	@Mock
	private ProjectRepository projectRepository;

	@Mock
	private UserRepository userRepository;

	@InjectMocks
	private TaskService taskService;

	private Project projectOfA;

	@BeforeEach
	void actAsOrgA() {
		TenantContext.set(ORG_A);
		projectOfA = withId(new Project());
		projectOfA.setOrganizationId(ORG_A);
	}

	@AfterEach
	void clearTenant() {
		TenantContext.clear();
	}

	@Test
	void createSetsOrganizationProjectAssigneeAndStatusTodo() {
		User alice = user(ORG_A);
		when(projectRepository.findByIdAndOrganizationId(projectOfA.getId(), ORG_A)).thenReturn(Optional.of(projectOfA));
		when(userRepository.findByIdAndOrganizationId(alice.getId(), ORG_A)).thenReturn(Optional.of(alice));
		when(taskRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

		Task task = taskService.create(projectOfA.getId(), new CreateTaskRequest(" Write docs ", null, alice.getId()));

		assertThat(task.getOrganizationId()).isEqualTo(ORG_A);
		assertThat(task.getProject()).isSameAs(projectOfA);
		assertThat(task.getAssignee()).isSameAs(alice);
		assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
		assertThat(task.getTitle()).isEqualTo("Write docs");
	}

	@Test
	void createWithoutAssigneeDoesNotLookUpUsers() {
		when(projectRepository.findByIdAndOrganizationId(projectOfA.getId(), ORG_A)).thenReturn(Optional.of(projectOfA));
		when(taskRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

		Task task = taskService.create(projectOfA.getId(), new CreateTaskRequest("Unassigned", null, null));

		assertThat(task.getAssignee()).isNull();
		verifyNoInteractions(userRepository);
	}

	@Test
	void createInOtherTenantsProjectIsNotFoundAndSavesNothing() {
		UUID projectOfB = UUID.randomUUID();
		when(projectRepository.findByIdAndOrganizationId(projectOfB, ORG_A)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> taskService.create(projectOfB, new CreateTaskRequest("Sneaky", null, null)))
				.isInstanceOf(ResourceNotFoundException.class);
		verify(taskRepository, never()).save(any());
	}

	@Test
	void createAssignedToOtherTenantsUserIsRejectedAndSavesNothing() {
		User bobOfB = user(ORG_B);
		when(projectRepository.findByIdAndOrganizationId(projectOfA.getId(), ORG_A)).thenReturn(Optional.of(projectOfA));
		when(userRepository.findByIdAndOrganizationId(bobOfB.getId(), ORG_A)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> taskService.create(projectOfA.getId(),
				new CreateTaskRequest("Cross-tenant", null, bobOfB.getId())))
				.isInstanceOf(InvalidReferenceException.class)
				.hasMessageContaining(bobOfB.getId().toString());
		verify(taskRepository, never()).save(any());
	}

	@Test
	void findAllByProjectListsOnlyCurrentOrganizationsTasks() {
		var pageable = PageRequest.of(0, 20);
		Page<Task> page = new PageImpl<>(List.of());
		when(projectRepository.existsByIdAndOrganizationId(projectOfA.getId(), ORG_A)).thenReturn(true);
		when(taskRepository.findAllByProjectIdAndOrganizationId(projectOfA.getId(), ORG_A, pageable)).thenReturn(page);

		assertThat(taskService.findAllByProject(projectOfA.getId(), pageable)).isSameAs(page);
	}

	@Test
	void findAllByOtherTenantsProjectIsNotFoundAndListsNothing() {
		UUID projectOfB = UUID.randomUUID();
		when(projectRepository.existsByIdAndOrganizationId(projectOfB, ORG_A)).thenReturn(false);

		assertThatThrownBy(() -> taskService.findAllByProject(projectOfB, PageRequest.of(0, 20)))
				.isInstanceOf(ResourceNotFoundException.class);
		verifyNoInteractions(taskRepository);
	}

	@Test
	void otherTenantsTaskIsNotFound() {
		UUID taskOfB = UUID.randomUUID();
		when(taskRepository.findByIdAndOrganizationId(taskOfB, ORG_A)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> taskService.findById(taskOfB)).isInstanceOf(ResourceNotFoundException.class);
	}

	@Test
	void updateReplacesFieldsAndNullAssigneeUnassigns() {
		Task task = task(user(ORG_A));
		when(taskRepository.findByIdAndOrganizationId(task.getId(), ORG_A)).thenReturn(Optional.of(task));

		taskService.update(task.getId(), new UpdateTaskRequest("Done now", "notes", TaskStatus.DONE, null));

		assertThat(task.getTitle()).isEqualTo("Done now");
		assertThat(task.getDescription()).isEqualTo("notes");
		assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
		assertThat(task.getAssignee()).isNull();
	}

	@Test
	void updateAssigningOtherTenantsUserIsRejectedAndLeavesTaskUntouched() {
		Task task = task(null);
		UUID bobOfB = UUID.randomUUID();
		when(taskRepository.findByIdAndOrganizationId(task.getId(), ORG_A)).thenReturn(Optional.of(task));
		when(userRepository.findByIdAndOrganizationId(bobOfB, ORG_A)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> taskService.update(task.getId(),
				new UpdateTaskRequest("Changed", null, TaskStatus.DONE, bobOfB)))
				.isInstanceOf(InvalidReferenceException.class);
		assertThat(task.getTitle()).isEqualTo("Original");
		assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
	}

	@Test
	void deleteRemovesOwnTask() {
		Task task = task(null);
		when(taskRepository.findByIdAndOrganizationId(task.getId(), ORG_A)).thenReturn(Optional.of(task));

		taskService.delete(task.getId());

		verify(taskRepository).delete(task);
	}

	@Test
	void deleteOfOtherTenantsTaskDeletesNothing() {
		UUID taskOfB = UUID.randomUUID();
		when(taskRepository.findByIdAndOrganizationId(taskOfB, ORG_A)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> taskService.delete(taskOfB)).isInstanceOf(ResourceNotFoundException.class);
		verify(taskRepository, never()).delete(any());
	}

	private Task task(User assignee) {
		Task task = withId(new Task());
		task.setOrganizationId(ORG_A);
		task.setProject(projectOfA);
		task.setAssignee(assignee);
		task.setTitle("Original");
		task.setStatus(TaskStatus.TODO);
		return task;
	}

	private static User user(UUID organizationId) {
		User user = withId(new User());
		user.setOrganizationId(organizationId);
		user.setRole(Role.USER);
		return user;
	}

	/** Hibernate normally generates the id; BaseEntity has no setter on purpose. */
	private static <T> T withId(T entity) {
		ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
		return entity;
	}

}

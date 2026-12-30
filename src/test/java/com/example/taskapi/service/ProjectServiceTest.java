package com.example.taskapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.taskapi.domain.Project;
import com.example.taskapi.dto.ProjectRequest;
import com.example.taskapi.exception.ResourceNotFoundException;
import com.example.taskapi.repository.ProjectRepository;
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

/** Unit tests: no Spring, no database. The repository is a Mockito mock. */
@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

	private static final UUID ORG_A = UUID.randomUUID();
	private static final UUID ORG_B = UUID.randomUUID();

	@Mock
	private ProjectRepository projectRepository;

	@InjectMocks
	private ProjectService projectService;

	@BeforeEach
	void actAsOrgA() {
		TenantContext.set(ORG_A);
	}

	@AfterEach
	void clearTenant() {
		TenantContext.clear();
	}

	@Test
	void createTakesOrganizationFromTenantContext() {
		when(projectRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

		Project created = projectService.create(new ProjectRequest("  Website  ", "Relaunch"));

		assertThat(created.getOrganizationId()).isEqualTo(ORG_A);
		assertThat(created.getName()).isEqualTo("Website");
		assertThat(created.getDescription()).isEqualTo("Relaunch");
	}

	@Test
	void findAllQueriesOnlyTheCurrentOrganization() {
		var pageable = PageRequest.of(0, 20);
		Page<Project> page = new PageImpl<>(List.of(project(ORG_A)));
		when(projectRepository.findAllByOrganizationId(ORG_A, pageable)).thenReturn(page);

		assertThat(projectService.findAll(pageable)).isSameAs(page);
	}

	@Test
	void findByIdReturnsOwnProject() {
		Project project = project(ORG_A);
		when(projectRepository.findByIdAndOrganizationId(project.getId(), ORG_A)).thenReturn(Optional.of(project));

		assertThat(projectService.findById(project.getId())).isSameAs(project);
	}

	@Test
	void otherTenantsProjectIsNotFound() {
		// The repository is asked for (id, ORG_A); org B's project doesn't match, so it returns empty
		Project projectOfB = project(ORG_B);
		when(projectRepository.findByIdAndOrganizationId(projectOfB.getId(), ORG_A)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> projectService.findById(projectOfB.getId()))
				.isInstanceOf(ResourceNotFoundException.class)
				.hasMessageContaining(projectOfB.getId().toString());
	}

	@Test
	void updateChangesOwnProject() {
		Project project = project(ORG_A);
		when(projectRepository.findByIdAndOrganizationId(project.getId(), ORG_A)).thenReturn(Optional.of(project));

		projectService.update(project.getId(), new ProjectRequest("Renamed", null));

		assertThat(project.getName()).isEqualTo("Renamed");
		assertThat(project.getDescription()).isNull();
	}

	@Test
	void updateOfOtherTenantsProjectIsNotFound() {
		UUID id = UUID.randomUUID();
		when(projectRepository.findByIdAndOrganizationId(id, ORG_A)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> projectService.update(id, new ProjectRequest("Hijacked", null)))
				.isInstanceOf(ResourceNotFoundException.class);
	}

	@Test
	void deleteRemovesOwnProject() {
		Project project = project(ORG_A);
		when(projectRepository.findByIdAndOrganizationId(project.getId(), ORG_A)).thenReturn(Optional.of(project));

		projectService.delete(project.getId());

		verify(projectRepository).delete(project);
	}

	@Test
	void deleteOfOtherTenantsProjectDeletesNothing() {
		UUID id = UUID.randomUUID();
		when(projectRepository.findByIdAndOrganizationId(id, ORG_A)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> projectService.delete(id)).isInstanceOf(ResourceNotFoundException.class);
		verify(projectRepository, never()).delete(any());
	}

	@Test
	void withoutTenantContextNothingIsQueried() {
		TenantContext.clear();

		assertThatThrownBy(() -> projectService.findAll(PageRequest.of(0, 20)))
				.isInstanceOf(IllegalStateException.class);
		verifyNoInteractions(projectRepository);
	}

	private static Project project(UUID organizationId) {
		Project project = new Project();
		// Hibernate normally generates the id; BaseEntity has no setter on purpose
		ReflectionTestUtils.setField(project, "id", UUID.randomUUID());
		project.setOrganizationId(organizationId);
		project.setName("Project");
		return project;
	}

}

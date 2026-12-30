package com.example.taskapi.service;

import com.example.taskapi.domain.Project;
import com.example.taskapi.dto.ProjectRequest;
import com.example.taskapi.exception.ResourceNotFoundException;
import com.example.taskapi.repository.ProjectRepository;
import com.example.taskapi.security.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Projects of the current organization. The organization id is only ever read from TenantContext. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectService {

	private final ProjectRepository projectRepository;

	@Transactional
	public Project create(ProjectRequest request) {
		Project project = new Project();
		project.setOrganizationId(TenantContext.get());
		apply(project, request);
		return projectRepository.save(project);
	}

	public Page<Project> findAll(Pageable pageable) {
		return projectRepository.findAllByOrganizationId(TenantContext.get(), pageable);
	}

	/** @throws ResourceNotFoundException also for another organization's project */
	public Project findById(UUID id) {
		return getOwned(id);
	}

	/** No save() needed: the loaded entity is managed, and Hibernate writes its changes at commit. */
	@Transactional
	public Project update(UUID id, ProjectRequest request) {
		Project project = getOwned(id);
		apply(project, request);
		return project;
	}

	/** The project's tasks are deleted by the database (ON DELETE CASCADE). */
	@Transactional
	public void delete(UUID id) {
		projectRepository.delete(getOwned(id));
	}

	private Project getOwned(UUID id) {
		return projectRepository.findByIdAndOrganizationId(id, TenantContext.get())
				.orElseThrow(() -> new ResourceNotFoundException("Project", id));
	}

	private static void apply(Project project, ProjectRequest request) {
		project.setName(request.name().trim());
		project.setDescription(request.description());
	}

}

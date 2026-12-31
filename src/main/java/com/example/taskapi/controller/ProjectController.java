package com.example.taskapi.controller;

import com.example.taskapi.dto.PaginatedResponse;
import com.example.taskapi.dto.ProjectRequest;
import com.example.taskapi.dto.ProjectResponse;
import com.example.taskapi.mapper.ProjectMapper;
import com.example.taskapi.service.ProjectService;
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

/** Projects of the caller's organization. Tenant checks happen in ProjectService; DELETE needs ADMIN or MANAGER. */
@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectController {

	private static final List<String> SORT_FIELDS = List.of("name", "createdAt", "updatedAt");

	private final ProjectService projectService;
	private final ProjectMapper projectMapper;

	/** ?page=0&size=20&sort=name,asc. Defaults to newest first, so pages are stable. Other sort fields: 400. */
	@GetMapping
	public PaginatedResponse<ProjectResponse> list(
			@ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
			Pageable pageable) {
		return PaginatedResponse.from(projectService.findAll(SortFields.allowOnly(pageable, SORT_FIELDS)),
				projectMapper::toResponse);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ProjectResponse create(@Valid @RequestBody ProjectRequest request) {
		return projectMapper.toResponse(projectService.create(request));
	}

	@GetMapping("/{id}")
	public ProjectResponse get(@PathVariable UUID id) {
		return projectMapper.toResponse(projectService.findById(id));
	}

	/** Full replacement: a missing description clears it. */
	@PutMapping("/{id}")
	public ProjectResponse update(@PathVariable UUID id, @Valid @RequestBody ProjectRequest request) {
		return projectMapper.toResponse(projectService.update(id, request));
	}

	/** Also deletes the project's tasks. */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id) {
		projectService.delete(id);
	}

}

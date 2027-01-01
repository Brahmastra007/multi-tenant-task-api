package com.example.taskapi.controller;

import com.example.taskapi.dto.PaginatedResponse;
import com.example.taskapi.dto.ProjectRequest;
import com.example.taskapi.dto.ProjectResponse;
import com.example.taskapi.mapper.ProjectMapper;
import com.example.taskapi.service.ProjectService;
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

/** Projects of the caller's organization. Tenant checks happen in ProjectService; DELETE needs ADMIN or MANAGER. */
@Tag(name = "Projects", description = "Projects of your organization. Another organization's project is a 404.")
// Class level: springdoc adds it to every endpoint below
@ApiResponse(responseCode = "401", description = "Missing or invalid access token")
@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectController {

	private static final List<String> SORT_FIELDS = List.of("name", "createdAt", "updatedAt");

	private final ProjectService projectService;
	private final ProjectMapper projectMapper;

	/** ?page=0&size=20&sort=name,asc. Defaults to newest first, so pages are stable. Other sort fields: 400. */
	@Operation(summary = "List projects", description = "Newest first by default. Sortable by name, createdAt, updatedAt.")
	// Declaring any @ApiResponse stops springdoc from generating the 200 itself (201/204 come from @ResponseStatus)
	@ApiResponse(responseCode = "200", description = "One page of projects")
	@ApiResponse(responseCode = "400", description = "Unknown sort field")
	@GetMapping
	public PaginatedResponse<ProjectResponse> list(
			@ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
			Pageable pageable) {
		return PaginatedResponse.from(projectService.findAll(SortFields.allowOnly(pageable, SORT_FIELDS)),
				projectMapper::toResponse);
	}

	@Operation(summary = "Create a project")
	@ApiResponse(responseCode = "400", description = "Invalid request body")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ProjectResponse create(@Valid @RequestBody ProjectRequest request) {
		return projectMapper.toResponse(projectService.create(request));
	}

	@Operation(summary = "Get a project")
	@ApiResponse(responseCode = "200", description = "The project")
	@ApiResponse(responseCode = "404", description = "Project not found")
	@GetMapping("/{id}")
	public ProjectResponse get(@PathVariable UUID id) {
		return projectMapper.toResponse(projectService.findById(id));
	}

	@Operation(summary = "Replace a project", description = "Full replacement: a missing description clears it.")
	@ApiResponse(responseCode = "200", description = "The updated project")
	@ApiResponse(responseCode = "400", description = "Invalid request body")
	@ApiResponse(responseCode = "404", description = "Project not found")
	@PutMapping("/{id}")
	public ProjectResponse update(@PathVariable UUID id, @Valid @RequestBody ProjectRequest request) {
		return projectMapper.toResponse(projectService.update(id, request));
	}

	@Operation(summary = "Delete a project", description = "Also deletes its tasks. Requires ADMIN or MANAGER.")
	@ApiResponse(responseCode = "403", description = "Role is USER")
	@ApiResponse(responseCode = "404", description = "Project not found")
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id) {
		projectService.delete(id);
	}

}

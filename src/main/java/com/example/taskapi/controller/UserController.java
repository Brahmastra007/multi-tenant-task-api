package com.example.taskapi.controller;

import com.example.taskapi.dto.CreateUserRequest;
import com.example.taskapi.dto.PaginatedResponse;
import com.example.taskapi.dto.UserResponse;
import com.example.taskapi.mapper.UserMapper;
import com.example.taskapi.service.UserService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Members of the caller's organization. ADMIN only: enforced for /api/users/** in SecurityConfig. */
@Tag(name = "Users", description = "Members of your organization. ADMIN only.")
@ApiResponse(responseCode = "401", description = "Missing or invalid access token")
@ApiResponse(responseCode = "403", description = "Role isn't ADMIN")
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

	/** Never passwordHash: sorting by it would reveal how the hashes compare. */
	private static final List<String> SORT_FIELDS = List.of("email", "role", "createdAt", "updatedAt");

	private final UserService userService;
	private final UserMapper userMapper;

	@Operation(summary = "List users", description = "Newest first by default. Sortable by email, role, createdAt, updatedAt.")
	@ApiResponse(responseCode = "200", description = "One page of users")
	@ApiResponse(responseCode = "400", description = "Unknown sort field")
	@GetMapping
	public PaginatedResponse<UserResponse> list(
			@ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
			Pageable pageable) {
		return PaginatedResponse.from(userService.findAll(SortFields.allowOnly(pageable, SORT_FIELDS)),
				userMapper::toResponse);
	}

	@Operation(summary = "Add a user", description = "Adds a member, with any role, to your organization.")
	@ApiResponse(responseCode = "400", description = "Invalid request body")
	@ApiResponse(responseCode = "409", description = "Email is already registered")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public UserResponse create(@Valid @RequestBody CreateUserRequest request) {
		return userMapper.toResponse(userService.create(request));
	}

	@Operation(summary = "Delete a user", description = "Their assigned tasks become unassigned.")
	@ApiResponse(responseCode = "404", description = "User not found")
	@ApiResponse(responseCode = "409", description = "You can't delete your own account")
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id) {
		userService.delete(id);
	}

}

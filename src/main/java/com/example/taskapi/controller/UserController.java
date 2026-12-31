package com.example.taskapi.controller;

import com.example.taskapi.dto.CreateUserRequest;
import com.example.taskapi.dto.PaginatedResponse;
import com.example.taskapi.dto.UserResponse;
import com.example.taskapi.mapper.UserMapper;
import com.example.taskapi.service.UserService;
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
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

	/** Never passwordHash: sorting by it would reveal how the hashes compare. */
	private static final List<String> SORT_FIELDS = List.of("email", "role", "createdAt", "updatedAt");

	private final UserService userService;
	private final UserMapper userMapper;

	@GetMapping
	public PaginatedResponse<UserResponse> list(
			@ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
			Pageable pageable) {
		return PaginatedResponse.from(userService.findAll(SortFields.allowOnly(pageable, SORT_FIELDS)),
				userMapper::toResponse);
	}

	/** Adds a member (any role) to the admin's own organization. */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public UserResponse create(@Valid @RequestBody CreateUserRequest request) {
		return userMapper.toResponse(userService.create(request));
	}

	/** Their assigned tasks become unassigned. An admin can't delete themselves (409). */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id) {
		userService.delete(id);
	}

}

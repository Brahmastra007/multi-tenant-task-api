package com.example.taskapi.dto;

import com.example.taskapi.domain.Role;
import java.time.Instant;
import java.util.UUID;

/** A user as returned by the API. Deliberately has no password hash. */
public record UserResponse(
		UUID id,
		String email,
		Role role,
		Instant createdAt) {
}

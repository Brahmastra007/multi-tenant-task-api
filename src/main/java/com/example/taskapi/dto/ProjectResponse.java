package com.example.taskapi.dto;

import java.time.Instant;
import java.util.UUID;

/** A project as returned by the API. No organization id: it is always the caller's own. */
public record ProjectResponse(
		UUID id,
		String name,
		String description,
		Instant createdAt,
		Instant updatedAt,
		UUID createdBy) {
}

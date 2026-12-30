package com.example.taskapi.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * New task; the project comes from the URL and the status starts as TODO.
 *
 * @param assigneeId optional; must be a user of the caller's organization
 */
public record CreateTaskRequest(
		@NotBlank @Size(max = 255) String title,
		@Size(max = 5000) String description,
		UUID assigneeId) {
}

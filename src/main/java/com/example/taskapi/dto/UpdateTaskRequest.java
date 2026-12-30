package com.example.taskapi.dto;

import com.example.taskapi.domain.TaskStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Full replacement (PUT) of a task's editable fields. The project can't be changed.
 *
 * @param assigneeId null unassigns the task; otherwise must be a user of the caller's organization
 */
public record UpdateTaskRequest(
		@NotBlank @Size(max = 255) String title,
		@Size(max = 5000) String description,
		@NotNull TaskStatus status,
		UUID assigneeId) {
}

package com.example.taskapi.dto;

import com.example.taskapi.domain.TaskStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * A task as returned by the API. Project and assignee are ids, not nested objects: they are lazy
 * proxies, and only their id can be read after the service's transaction has ended.
 *
 * @param assigneeId null when the task is unassigned
 */
public record TaskResponse(
		UUID id,
		UUID projectId,
		UUID assigneeId,
		String title,
		String description,
		TaskStatus status,
		Instant createdAt,
		Instant updatedAt,
		UUID createdBy) {
}

package com.example.taskapi.dto;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/**
 * One page of a list endpoint. Spring Data's Page isn't returned directly: its JSON is an internal
 * detail of PageImpl, while this record is a small contract that stays the same.
 *
 * @param page zero-based page number
 */
public record PaginatedResponse<T>(
		List<T> content,
		int page,
		int size,
		long totalElements,
		int totalPages) {

	/** Converts each entity on the page with {@code mapper}, e.g. {@code projectMapper::toResponse}. */
	public static <E, T> PaginatedResponse<T> from(Page<E> page, Function<E, T> mapper) {
		return new PaginatedResponse<>(
				page.getContent().stream().map(mapper).toList(),
				page.getNumber(),
				page.getSize(),
				page.getTotalElements(),
				page.getTotalPages());
	}

}

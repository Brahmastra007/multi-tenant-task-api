package com.example.taskapi.controller;

import com.example.taskapi.exception.InvalidSortException;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Whitelist for {@code ?sort=}. Without it, Spring Data sorts by any entity property (users by passwordHash,
 * which leaks hash order) and an unknown name fails deep inside the query instead of as a clear 400.
 */
final class SortFields {

	private SortFields() {
	}

	/** Returns {@code pageable} unchanged if every sort property is in {@code allowed}. */
	static Pageable allowOnly(Pageable pageable, List<String> allowed) {
		for (Sort.Order order : pageable.getSort()) {
			if (!allowed.contains(order.getProperty())) {
				throw new InvalidSortException(order.getProperty(), allowed);
			}
		}
		return pageable;
	}

}

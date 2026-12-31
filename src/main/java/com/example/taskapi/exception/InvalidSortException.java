package com.example.taskapi.exception;

import java.util.Collection;

/** {@code ?sort=} names a field the endpoint doesn't allow sorting by. Answered with 400 Bad Request. */
public class InvalidSortException extends RuntimeException {

	public InvalidSortException(String property, Collection<String> allowed) {
		super("Cannot sort by '" + property + "'. Allowed: " + String.join(", ", allowed));
	}

}

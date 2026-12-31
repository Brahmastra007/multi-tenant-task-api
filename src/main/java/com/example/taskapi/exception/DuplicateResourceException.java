package com.example.taskapi.exception;

/** The resource already exists, e.g. a registered email. Answered with 409 Conflict. */
public class DuplicateResourceException extends RuntimeException {

	public DuplicateResourceException(String message) {
		super(message);
	}

}

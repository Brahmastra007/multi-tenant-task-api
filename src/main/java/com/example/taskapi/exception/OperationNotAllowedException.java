package com.example.taskapi.exception;

/**
 * A valid request that a business rule forbids in the current state, e.g. an admin deleting their own
 * account. Not 403: the role is fine, the situation is not. Answered with 409 Conflict.
 */
public class OperationNotAllowedException extends RuntimeException {

	public OperationNotAllowedException(String message) {
		super(message);
	}

}

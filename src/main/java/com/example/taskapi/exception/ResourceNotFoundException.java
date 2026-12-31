package com.example.taskapi.exception;

import java.util.UUID;

/**
 * The resource does not exist in the caller's organization. Also used for another tenant's resources:
 * answering 404 instead of 403 doesn't reveal that the id exists elsewhere. Answered with 404 Not Found.
 */
public class ResourceNotFoundException extends RuntimeException {

	public ResourceNotFoundException(String resource, UUID id) {
		super(resource + " with id [" + id + "] not found");
	}

}

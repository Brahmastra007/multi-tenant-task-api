package com.example.taskapi.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * The request body refers to something that isn't in the caller's organization, e.g. an assignee from
 * another tenant. 400, not 404: the URL is fine, the input is not. Answered with 400 Bad Request.
 */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidReferenceException extends RuntimeException {

	public InvalidReferenceException(String message) {
		super(message);
	}

}

package com.example.taskapi.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/**
 * The body of every error response, from controllers (GlobalExceptionHandler) and from the security filters
 * (SecurityErrorHandler). {@code fieldErrors} appears only for validation failures.
 */
public record ErrorResponse(
		Instant timestamp,
		int status,
		String error,
		String message,
		String path,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldError> fieldErrors) {

	/** One invalid request field, e.g. {@code {"field": "email", "message": "must be a well-formed email address"}}. */
	public record FieldError(String field, String message) {
	}

	public static ErrorResponse of(HttpStatusCode status, String message, String path) {
		return of(status, message, path, List.of());
	}

	public static ErrorResponse of(HttpStatusCode status, String message, String path, List<FieldError> fieldErrors) {
		return new ErrorResponse(Instant.now(), status.value(), reasonPhrase(status), message, path, fieldErrors);
	}

	/** "Not Found" for 404. HttpStatusCode can hold non-standard codes, which have no name. */
	private static String reasonPhrase(HttpStatusCode status) {
		HttpStatus known = HttpStatus.resolve(status.value());
		return known != null ? known.getReasonPhrase() : String.valueOf(status.value());
	}

}

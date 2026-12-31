package com.example.taskapi.exception;

import com.example.taskapi.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every exception thrown by a controller (or the services it calls) into an {@link ErrorResponse}.
 * Spring picks the handler with the closest matching exception type, so the Exception catch-all only
 * gets what nothing else handles.
 * <p>
 * The base class already maps Spring MVC's own exceptions to the right status (405 wrong method,
 * 400 malformed JSON or non-UUID id, 404 unknown URL, ...); we only replace their body via
 * {@link #handleExceptionInternal}. Errors from the security filters never reach this class; see
 * SecurityErrorHandler.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	private static final String UNEXPECTED_ERROR = "Unexpected error";

	@ExceptionHandler(ResourceNotFoundException.class)
	ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
		return error(HttpStatus.NOT_FOUND, ex.getMessage(), request);
	}

	@ExceptionHandler({ InvalidReferenceException.class, InvalidSortException.class })
	ResponseEntity<ErrorResponse> handleBadRequest(RuntimeException ex, HttpServletRequest request) {
		return error(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
	}

	/** Safety net behind the sort whitelist: Spring Data's "no such property" while building a query. */
	@ExceptionHandler(PropertyReferenceException.class)
	ResponseEntity<ErrorResponse> handleUnknownProperty(PropertyReferenceException ex, HttpServletRequest request) {
		return error(HttpStatus.BAD_REQUEST, "Unknown property '" + ex.getPropertyName() + "'", request);
	}

	@ExceptionHandler({ DuplicateResourceException.class, OperationNotAllowedException.class })
	ResponseEntity<ErrorResponse> handleConflict(RuntimeException ex, HttpServletRequest request) {
		return error(HttpStatus.CONFLICT, ex.getMessage(), request);
	}

	/**
	 * A database constraint stopped the write, e.g. two simultaneous registrations with the same email that
	 * both passed the existsByEmail check. The database's message names tables and constraints, so it is
	 * only logged.
	 */
	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex,
			HttpServletRequest request) {
		log.warn("Constraint violation on {}: {}", request.getRequestURI(), ex.getMostSpecificCause().getMessage());
		return error(HttpStatus.CONFLICT, "The request conflicts with existing data", request);
	}

	/**
	 * Thrown inside a controller call: wrong password at login (BadCredentialsException) or a bad refresh
	 * token (InvalidTokenException). Without this handler, the catch-all would turn them into 500.
	 */
	@ExceptionHandler(AuthenticationException.class)
	ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
		return error(HttpStatus.UNAUTHORIZED, ex.getMessage(), request);
	}

	/** Spring Security's 403, should a method-level check (e.g. @PreAuthorize) ever be added. */
	@ExceptionHandler(AccessDeniedException.class)
	ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
		return error(HttpStatus.FORBIDDEN, "Access denied", request);
	}

	/** Anything unexpected (a bug): the details go to the log, never to the client. */
	@ExceptionHandler(Exception.class)
	ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
		log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);
		return error(HttpStatus.INTERNAL_SERVER_ERROR, UNEXPECTED_ERROR, request);
	}

	/** @Valid failed on a request body: one entry per invalid field. */
	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		List<ErrorResponse.FieldError> fieldErrors = new ArrayList<>();
		ex.getBindingResult().getFieldErrors().forEach(error -> fieldErrors
				.add(new ErrorResponse.FieldError(error.getField(), error.getDefaultMessage())));
		// Rules on the whole object rather than one field (none exist yet) are listed under the object's name
		ex.getBindingResult().getGlobalErrors().forEach(error -> fieldErrors
				.add(new ErrorResponse.FieldError(error.getObjectName(), error.getDefaultMessage())));
		ErrorResponse body = ErrorResponse.of(status, "Validation failed", path(request), fieldErrors);
		return handleExceptionInternal(ex, body, headers, status, request);
	}

	/**
	 * Every base-class handler ends here. {@code body} is normally Spring's ProblemDetail; we keep its status
	 * and short "detail" text (e.g. "Failed to read request") and return our envelope instead.
	 */
	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
			HttpStatusCode statusCode, WebRequest request) {
		if (!(body instanceof ErrorResponse)) {
			String message;
			if (statusCode.is5xxServerError()) {
				log.error("Request failed on {}", path(request), ex);
				message = UNEXPECTED_ERROR;
			} else if (body instanceof ProblemDetail problem && problem.getDetail() != null) {
				message = problem.getDetail();
			} else {
				message = ex.getMessage();
			}
			body = ErrorResponse.of(statusCode, message, path(request));
		}
		return super.handleExceptionInternal(ex, body, headers, statusCode, request);
	}

	private static ResponseEntity<ErrorResponse> error(HttpStatus status, String message,
			HttpServletRequest request) {
		return ResponseEntity.status(status).body(ErrorResponse.of(status, message, request.getRequestURI()));
	}

	private static String path(WebRequest request) {
		return ((ServletWebRequest) request).getRequest().getRequestURI();
	}

}

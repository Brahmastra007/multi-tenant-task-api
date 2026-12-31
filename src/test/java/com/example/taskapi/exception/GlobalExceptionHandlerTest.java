package com.example.taskapi.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.taskapi.domain.Project;
import com.example.taskapi.dto.ErrorResponse;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.data.core.TypeInformation;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Cases the API can't trigger on demand: a unique-constraint race, a sort field that slips past the
 * whitelist, and a bug. Calls the handler methods directly; no Spring context needed.
 */
class GlobalExceptionHandlerTest {

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
	private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/users");

	@Test
	void constraintViolationIs409WithoutDatabaseDetails() {
		var ex = new DataIntegrityViolationException("could not execute statement",
				new SQLException("duplicate key value violates unique constraint \"users_email_key\""));

		ResponseEntity<ErrorResponse> response = handler.handleDataIntegrity(ex, request);

		assertThat(response.getStatusCode().value()).isEqualTo(409);
		assertThat(response.getBody().message()).isEqualTo("The request conflicts with existing data")
				.doesNotContain("users_email_key");
		assertThat(response.getBody().path()).isEqualTo("/api/users");
	}

	@Test
	void unknownPropertyIs400() {
		var ex = new PropertyReferenceException("foo", TypeInformation.of(Project.class), List.of());

		ResponseEntity<ErrorResponse> response = handler.handleUnknownProperty(ex, request);

		assertThat(response.getStatusCode().value()).isEqualTo(400);
		assertThat(response.getBody().message()).isEqualTo("Unknown property 'foo'");
	}

	@Test
	void unexpectedExceptionIs500WithoutItsMessage() {
		var ex = new IllegalStateException("secret internal detail");

		ResponseEntity<ErrorResponse> response = handler.handleUnexpected(ex, request);

		assertThat(response.getStatusCode().value()).isEqualTo(500);
		assertThat(response.getBody().error()).isEqualTo("Internal Server Error");
		assertThat(response.getBody().message()).isEqualTo("Unexpected error");
	}

}

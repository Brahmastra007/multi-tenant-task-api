package com.example.taskapi.exception;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.AbstractIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Every kind of error answers with the same JSON envelope: timestamp, status, error, message, path. */
class ErrorResponseIntegrationTest extends AbstractIntegrationTest {

	@Test
	void notFoundHasTheEnvelope() throws Exception {
		LoggedInUser user = registerNewOrganization();
		UUID id = UUID.randomUUID();

		expectEnvelope(mockMvc.perform(as(user, get("/api/projects/" + id))), 404, "Not Found",
				"/api/projects/" + id)
				.andExpect(jsonPath("$.message").value("Project with id [" + id + "] not found"))
				.andExpect(jsonPath("$.fieldErrors").doesNotExist());
	}

	@Test
	void validationErrorsListEachField() throws Exception {
		LoggedInUser user = registerNewOrganization();

		expectEnvelope(mockMvc.perform(as(user, post("/api/projects"), """
				{"name": " "}""")), 400, "Bad Request", "/api/projects")
				.andExpect(jsonPath("$.message").value("Validation failed"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
				.andExpect(jsonPath("$.fieldErrors[0].message").isNotEmpty());
	}

	@Test
	void malformedJsonIs400WithoutParserDetails() throws Exception {
		LoggedInUser user = registerNewOrganization();

		expectEnvelope(mockMvc.perform(as(user, post("/api/projects"), "{not json")), 400, "Bad Request",
				"/api/projects")
				.andExpect(jsonPath("$.message").value("Failed to read request"));
	}

	@Test
	void nonUuidIdIs400() throws Exception {
		LoggedInUser user = registerNewOrganization();

		expectEnvelope(mockMvc.perform(as(user, get("/api/tasks/not-a-uuid"))), 400, "Bad Request",
				"/api/tasks/not-a-uuid");
	}

	@Test
	void unknownSortFieldIs400AndNamesTheAllowedOnes() throws Exception {
		LoggedInUser user = registerNewOrganization();

		expectEnvelope(mockMvc.perform(as(user, get("/api/projects").param("sort", "foo"))), 400, "Bad Request",
				"/api/projects")
				.andExpect(jsonPath("$.message").value("Cannot sort by 'foo'. Allowed: name, createdAt, updatedAt"));
	}

	@Test
	void usersCannotBeSortedByPasswordHash() throws Exception {
		LoggedInUser admin = registerNewOrganization();

		expectEnvelope(mockMvc.perform(as(admin, get("/api/users").param("sort", "passwordHash,asc"))), 400,
				"Bad Request", "/api/users");
	}

	@Test
	void allowedSortFieldsStillWork() throws Exception {
		LoggedInUser user = registerNewOrganization();
		String projectId = createProject(user, "Sorted");

		mockMvc.perform(as(user, get("/api/projects").param("sort", "name,asc"))).andExpect(status().isOk());
		mockMvc.perform(as(user, get("/api/projects/" + projectId + "/tasks").param("sort", "status")))
				.andExpect(status().isOk());
		mockMvc.perform(as(user, get("/api/users").param("sort", "email"))).andExpect(status().isOk());
	}

	@Test
	void missingOrInvalidTokenIs401FromTheSecurityFilters() throws Exception {
		expectEnvelope(mockMvc.perform(get("/api/projects")), 401, "Unauthorized", "/api/projects")
				.andExpect(jsonPath("$.message").value("Missing or invalid access token"));
		expectEnvelope(mockMvc.perform(get("/api/projects").header(HttpHeaders.AUTHORIZATION, "Bearer nonsense")),
				401, "Unauthorized", "/api/projects");
	}

	@Test
	void wrongPasswordIs401() throws Exception {
		String email = uniqueEmail();
		mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
				{"organizationName": "Org", "email": "%s", "password": "%s"}""".formatted(email, PASSWORD)))
				.andExpect(status().isCreated());

		expectEnvelope(mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
				{"email": "%s", "password": "wrong-password"}""".formatted(email))), 401, "Unauthorized",
				"/api/auth/login");
	}

	@Test
	void wrongRoleIs403FromTheSecurityFilters() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String projectId = createProject(admin, "Protected");
		String email = uniqueEmail();
		mockMvc.perform(as(admin, post("/api/users"), """
				{"email": "%s", "password": "%s", "role": "USER"}""".formatted(email, PASSWORD)))
				.andExpect(status().isCreated());
		LoggedInUser user = login(email, PASSWORD);

		expectEnvelope(mockMvc.perform(as(user, delete("/api/projects/" + projectId))), 403, "Forbidden",
				"/api/projects/" + projectId)
				.andExpect(jsonPath("$.message").value("Access denied"));
	}

	@Test
	void duplicateEmailIs409() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String email = uniqueEmail();
		String body = """
				{"email": "%s", "password": "%s", "role": "USER"}""".formatted(email, PASSWORD);
		mockMvc.perform(as(admin, post("/api/users"), body)).andExpect(status().isCreated());

		expectEnvelope(mockMvc.perform(as(admin, post("/api/users"), body)), 409, "Conflict", "/api/users")
				.andExpect(jsonPath("$.message").value("Email is already registered"));
	}

	@Test
	void unknownUrlIs404AndWrongMethodIs405() throws Exception {
		LoggedInUser user = registerNewOrganization();

		expectEnvelope(mockMvc.perform(as(user, get("/api/nothing-here"))), 404, "Not Found", "/api/nothing-here");
		expectEnvelope(mockMvc.perform(as(user, patch("/api/projects"))), 405, "Method Not Allowed",
				"/api/projects");
	}

	private static ResultActions expectEnvelope(ResultActions result, int status, String error, String path)
			throws Exception {
		return result
				.andExpect(status().is(status))
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
				.andExpect(jsonPath("$.timestamp").value(containsString("T")))
				.andExpect(jsonPath("$.status").value(status))
				.andExpect(jsonPath("$.error").value(error))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.path").value(path));
	}

}

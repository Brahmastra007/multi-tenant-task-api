package com.example.taskapi;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.security.JwtTokenProvider;
import com.example.taskapi.security.UserPrincipal;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Base for HTTP-level tests: full app, MockMvc, real Postgres. Subclasses add no context configuration,
 * so Spring builds the context (and starts the container) once and reuses it for all of them.
 * The database is shared, so each test registers its own organization instead of relying on a clean state.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class AbstractIntegrationTest {

	protected static final String PASSWORD = "correct-horse-battery";

	@Autowired
	protected MockMvc mockMvc;

	@Autowired
	protected JwtTokenProvider tokenProvider;

	/** A logged-in caller: their access token and the ids it carries. */
	protected record LoggedInUser(String accessToken, UUID id, UUID organizationId) {

		String bearer() {
			return "Bearer " + accessToken;
		}

	}

	/** Registers a new organization; the returned user is its ADMIN. */
	protected LoggedInUser registerNewOrganization() throws Exception {
		String email = uniqueEmail();
		String body = mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"organizationName": "Org of %s", "email": "%s", "password": "%s"}"""
						.formatted(email, email, PASSWORD)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return loggedIn(JsonPath.read(body, "$.accessToken"));
	}

	/** Logs in with email and password over the API. */
	protected LoggedInUser login(String email, String password) throws Exception {
		String body = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email": "%s", "password": "%s"}""".formatted(email, password)))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return loggedIn(JsonPath.read(body, "$.accessToken"));
	}

	/** Creates a project as {@code user} and returns its id. */
	protected String createProject(LoggedInUser user, String name) throws Exception {
		String body = mockMvc.perform(as(user, post("/api/projects"), """
				{"name": "%s"}""".formatted(name)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	/**
	 * Creates a task in a project as {@code user} and returns its id.
	 * @param assigneeId a user id, or null for an unassigned task
	 */
	protected String createTask(LoggedInUser user, String projectId, String title, String assigneeId)
			throws Exception {
		String assignee = assigneeId == null ? "null" : "\"" + assigneeId + "\"";
		String body = mockMvc.perform(as(user, post("/api/projects/" + projectId + "/tasks"), """
				{"title": "%s", "assigneeId": %s}""".formatted(title, assignee)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	/** Creates a user in the admin's organization (password {@link #PASSWORD}) and returns their id. */
	protected String createUser(LoggedInUser admin, String email, String role) throws Exception {
		String body = mockMvc.perform(as(admin, post("/api/users"), createUserJson(email, role)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	protected static String createUserJson(String email, String role) {
		return """
				{"email": "%s", "password": "%s", "role": "%s"}""".formatted(email, PASSWORD, role);
	}

	/** Adds the user's Bearer token to a request. */
	protected static MockHttpServletRequestBuilder as(LoggedInUser user, MockHttpServletRequestBuilder request) {
		return request.header(HttpHeaders.AUTHORIZATION, user.bearer());
	}

	/** Adds the user's Bearer token and a JSON body to a request. */
	protected static MockHttpServletRequestBuilder as(LoggedInUser user, MockHttpServletRequestBuilder request,
			String json) {
		return as(user, request).contentType(MediaType.APPLICATION_JSON).content(json);
	}

	protected static String uniqueEmail() {
		return "user-" + UUID.randomUUID() + "@test.example";
	}

	private LoggedInUser loggedIn(String accessToken) {
		UserPrincipal principal = tokenProvider.parseAccessToken(accessToken);
		return new LoggedInUser(accessToken, principal.id(), principal.organizationId());
	}

}

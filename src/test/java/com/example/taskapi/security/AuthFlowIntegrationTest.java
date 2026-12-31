package com.example.taskapi.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** The whole sign-up journey a client goes through, using only real endpoints and the tokens they return. */
class AuthFlowIntegrationTest extends AbstractIntegrationTest {

	@Test
	void registerThenLoginThenUseAndRefreshTheToken() throws Exception {
		String email = uniqueEmail();

		// 1. Register: creates the organization and its first (ADMIN) user
		mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
				{"organizationName": "Acme", "email": "%s", "password": "%s"}""".formatted(email, PASSWORD)))
				.andExpect(status().isCreated());

		// 2. Log in with the same credentials
		String login = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
				{"email": "%s", "password": "%s"}""".formatted(email, PASSWORD)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andReturn().getResponse().getContentAsString();
		String accessToken = JsonPath.read(login, "$.accessToken");
		String refreshToken = JsonPath.read(login, "$.refreshToken");

		// 3. The access token opens a protected endpoint; the new organization starts empty
		mockMvc.perform(get("/api/projects").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(0));
		mockMvc.perform(post("/api/projects").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"name": "First project"}"""))
				.andExpect(status().isCreated());

		// 4. Exchange the refresh token for a new pair
		String refreshed = mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"refreshToken": "%s"}""".formatted(refreshToken)))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String newAccessToken = JsonPath.read(refreshed, "$.accessToken");

		// 5. The new token is for the same organization: it sees the project created with the old one
		mockMvc.perform(get("/api/projects").header(HttpHeaders.AUTHORIZATION, "Bearer " + newAccessToken))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].name").value("First project"));
	}

	@Test
	void withoutATokenTheSameEndpointIs401WithTheErrorEnvelope() throws Exception {
		mockMvc.perform(get("/api/projects"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.status").value(401))
				.andExpect(jsonPath("$.error").value("Unauthorized"))
				.andExpect(jsonPath("$.path").value("/api/projects"));
	}

}

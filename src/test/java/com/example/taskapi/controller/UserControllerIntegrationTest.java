package com.example.taskapi.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.AbstractIntegrationTest;
import com.example.taskapi.domain.Role;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

class UserControllerIntegrationTest extends AbstractIntegrationTest {

	@Test
	void adminCreatesMemberWhoCanLogInToTheSameOrganization() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String email = uniqueEmail();

		mockMvc.perform(as(admin, post("/api/users"), createUserJson(email.toUpperCase(), "MANAGER")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andExpect(jsonPath("$.email").value(email))
				.andExpect(jsonPath("$.role").value("MANAGER"))
				.andExpect(jsonPath("$.passwordHash").doesNotExist());

		LoggedInUser manager = login(email, PASSWORD);
		assertThat(manager.organizationId()).isEqualTo(admin.organizationId());
		assertThat(tokenProvider.parseAccessToken(manager.accessToken()).role()).isEqualTo(Role.MANAGER);
	}

	@Test
	void listShowsOnlyOwnOrganizationWithoutPasswordHashes() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		registerNewOrganization(); // another tenant's admin must not appear
		createUser(admin, uniqueEmail(), "USER");

		mockMvc.perform(as(admin, get("/api/users")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.content[0].passwordHash").doesNotExist())
				.andExpect(jsonPath("$.content[1].passwordHash").doesNotExist());
	}

	@Test
	void emailUsedInAnyOrganizationReturns409() throws Exception {
		LoggedInUser adminA = registerNewOrganization();
		LoggedInUser adminB = registerNewOrganization();
		String email = uniqueEmail();
		createUser(adminA, email, "USER");

		mockMvc.perform(as(adminB, post("/api/users"), createUserJson(email, "USER")))
				.andExpect(status().isConflict());
	}

	@Test
	void nonAdminsCannotManageUsers() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String email = uniqueEmail();
		createUser(admin, email, "MANAGER");
		LoggedInUser manager = login(email, PASSWORD);

		mockMvc.perform(as(manager, get("/api/users"))).andExpect(status().isForbidden());
		mockMvc.perform(as(manager, post("/api/users"), createUserJson(uniqueEmail(), "ADMIN")))
				.andExpect(status().isForbidden());
		mockMvc.perform(as(manager, delete("/api/users/" + admin.id()))).andExpect(status().isForbidden());
	}

	@Test
	void adminDeletesMemberButNotThemselves() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String memberId = createUser(admin, uniqueEmail(), "USER");

		mockMvc.perform(as(admin, delete("/api/users/" + memberId))).andExpect(status().isNoContent());
		mockMvc.perform(as(admin, delete("/api/users/" + memberId))).andExpect(status().isNotFound());
		mockMvc.perform(as(admin, delete("/api/users/" + admin.id()))).andExpect(status().isConflict());
	}

	@Test
	void invalidBodyReturns400() throws Exception {
		LoggedInUser admin = registerNewOrganization();

		mockMvc.perform(as(admin, post("/api/users"), createUserJson("not-an-email", "USER")))
				.andExpect(status().isBadRequest());
		mockMvc.perform(as(admin, post("/api/users"), createUserJson(uniqueEmail(), "SUPERUSER")))
				.andExpect(status().isBadRequest());
	}

	private String createUser(LoggedInUser admin, String email, String role) throws Exception {
		String body = mockMvc.perform(as(admin, post("/api/users"), createUserJson(email, role)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

	private static String createUserJson(String email, String role) {
		return """
				{"email": "%s", "password": "%s", "role": "%s"}""".formatted(email, PASSWORD, role);
	}

}

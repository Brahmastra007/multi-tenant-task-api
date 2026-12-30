package com.example.taskapi.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.AbstractIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

class ProjectControllerIntegrationTest extends AbstractIntegrationTest {

	@Test
	void createReturns201WithProjectButNoOrganizationId() throws Exception {
		LoggedInUser admin = registerNewOrganization();

		mockMvc.perform(as(admin, post("/api/projects"), """
				{"name": "  Website  ", "description": "Relaunch"}"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andExpect(jsonPath("$.name").value("Website"))
				.andExpect(jsonPath("$.description").value("Relaunch"))
				.andExpect(jsonPath("$.createdAt").isNotEmpty())
				.andExpect(jsonPath("$.createdBy").value(admin.id().toString()))
				.andExpect(jsonPath("$.organizationId").doesNotExist());
	}

	@Test
	void listIsPaginatedNewestFirst() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		createProject(admin, "First");
		createProject(admin, "Second");
		createProject(admin, "Third");

		mockMvc.perform(as(admin, get("/api/projects").param("size", "2")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.content[0].name").value("Third"))
				.andExpect(jsonPath("$.content[1].name").value("Second"))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(2))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.totalPages").value(2));

		mockMvc.perform(as(admin, get("/api/projects").param("size", "2").param("page", "1")))
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].name").value("First"));
	}

	@Test
	void pageSizeAboveMaximumIsReducedTo100() throws Exception {
		LoggedInUser admin = registerNewOrganization();

		mockMvc.perform(as(admin, get("/api/projects").param("size", "500")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.size").value(100));
	}

	@Test
	void updateReplacesFieldsAndDeleteRemovesProject() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String id = JsonPath.read(mockMvc.perform(as(admin, post("/api/projects"), """
				{"name": "Old", "description": "Will be cleared"}"""))
				.andReturn().getResponse().getContentAsString(), "$.id");

		// PUT is a full replacement: no description in the body clears it
		mockMvc.perform(as(admin, put("/api/projects/" + id), """
				{"name": "New"}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("New"))
				.andExpect(jsonPath("$.description").value(nullValue()));

		mockMvc.perform(as(admin, delete("/api/projects/" + id)))
				.andExpect(status().isNoContent());
		mockMvc.perform(as(admin, get("/api/projects/" + id)))
				.andExpect(status().isNotFound());
	}

	@Test
	void invalidBodyOrMalformedIdReturns400() throws Exception {
		LoggedInUser admin = registerNewOrganization();

		mockMvc.perform(as(admin, post("/api/projects"), """
				{"name": "   "}"""))
				.andExpect(status().isBadRequest());
		mockMvc.perform(as(admin, get("/api/projects/not-a-uuid")))
				.andExpect(status().isBadRequest());
	}

	@Test
	void otherOrganizationsProjectIsNotFound() throws Exception {
		LoggedInUser adminA = registerNewOrganization();
		LoggedInUser adminB = registerNewOrganization();
		String projectOfA = createProject(adminA, "Secret");

		mockMvc.perform(as(adminB, get("/api/projects/" + projectOfA))).andExpect(status().isNotFound());
		mockMvc.perform(as(adminB, put("/api/projects/" + projectOfA), """
				{"name": "Hijacked"}""")).andExpect(status().isNotFound());
		mockMvc.perform(as(adminB, delete("/api/projects/" + projectOfA))).andExpect(status().isNotFound());
		mockMvc.perform(as(adminB, get("/api/projects"))).andExpect(jsonPath("$.totalElements").value(0));

		mockMvc.perform(as(adminA, get("/api/projects/" + projectOfA)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("Secret"));
	}

}

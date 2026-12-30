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

class TaskControllerIntegrationTest extends AbstractIntegrationTest {

	@Test
	void createReturns201AsTodoWithProjectAndAssigneeIds() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String projectId = createProject(admin, "Website");

		mockMvc.perform(as(admin, post("/api/projects/" + projectId + "/tasks"), """
				{"title": "Write copy", "assigneeId": "%s"}""".formatted(admin.id())))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andExpect(jsonPath("$.projectId").value(projectId))
				.andExpect(jsonPath("$.assigneeId").value(admin.id().toString()))
				.andExpect(jsonPath("$.status").value("TODO"))
				.andExpect(jsonPath("$.organizationId").doesNotExist());
	}

	/**
	 * The regression test for lazy loading: this GET loads the task in a new transaction, so project and
	 * assignee are lazy proxies, and the mapper reads their ids after that transaction has ended.
	 */
	@Test
	void taskLoadedInNewRequestMapsLazyProjectAndAssigneeIds() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String projectId = createProject(admin, "Website");
		String taskId = createTask(admin, projectId, "Write copy", admin.id().toString());

		mockMvc.perform(as(admin, get("/api/tasks/" + taskId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.projectId").value(projectId))
				.andExpect(jsonPath("$.assigneeId").value(admin.id().toString()));

		mockMvc.perform(as(admin, get("/api/projects/" + projectId + "/tasks")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].id").value(taskId))
				.andExpect(jsonPath("$.content[0].assigneeId").value(admin.id().toString()));
	}

	@Test
	void updateChangesStatusAndCanUnassign() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String taskId = createTask(admin, createProject(admin, "Website"), "Write copy", admin.id().toString());

		mockMvc.perform(as(admin, put("/api/tasks/" + taskId), """
				{"title": "Write copy", "status": "IN_PROGRESS", "assigneeId": null}"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
				.andExpect(jsonPath("$.assigneeId").value(nullValue()));
	}

	@Test
	void deleteReturns204AndTaskIsGone() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String taskId = createTask(admin, createProject(admin, "Website"), "Write copy", null);

		mockMvc.perform(as(admin, delete("/api/tasks/" + taskId))).andExpect(status().isNoContent());
		mockMvc.perform(as(admin, get("/api/tasks/" + taskId))).andExpect(status().isNotFound());
	}

	@Test
	void assigneeFromAnotherOrganizationReturns400() throws Exception {
		LoggedInUser adminA = registerNewOrganization();
		LoggedInUser adminB = registerNewOrganization();
		String projectOfA = createProject(adminA, "Website");

		mockMvc.perform(as(adminA, post("/api/projects/" + projectOfA + "/tasks"), """
				{"title": "Write copy", "assigneeId": "%s"}""".formatted(adminB.id())))
				.andExpect(status().isBadRequest());
	}

	@Test
	void otherOrganizationsProjectAndTasksAreNotFound() throws Exception {
		LoggedInUser adminA = registerNewOrganization();
		LoggedInUser adminB = registerNewOrganization();
		String projectOfA = createProject(adminA, "Website");
		String taskOfA = createTask(adminA, projectOfA, "Write copy", null);

		mockMvc.perform(as(adminB, get("/api/projects/" + projectOfA + "/tasks"))).andExpect(status().isNotFound());
		mockMvc.perform(as(adminB, post("/api/projects/" + projectOfA + "/tasks"), """
				{"title": "Sneaky"}""")).andExpect(status().isNotFound());
		mockMvc.perform(as(adminB, get("/api/tasks/" + taskOfA))).andExpect(status().isNotFound());
	}

	@Test
	void invalidBodyReturns400() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String projectId = createProject(admin, "Website");
		String taskId = createTask(admin, projectId, "Write copy", null);

		mockMvc.perform(as(admin, post("/api/projects/" + projectId + "/tasks"), """
				{"title": ""}"""))
				.andExpect(status().isBadRequest());
		// status is @NotNull on update
		mockMvc.perform(as(admin, put("/api/tasks/" + taskId), """
				{"title": "Write copy"}"""))
				.andExpect(status().isBadRequest());
		// Not one of TODO, IN_PROGRESS, DONE: Jackson can't build the enum
		mockMvc.perform(as(admin, put("/api/tasks/" + taskId), """
				{"title": "Write copy", "status": "FINISHED"}"""))
				.andExpect(status().isBadRequest());
	}

	/** @param assigneeId a user id, or null for an unassigned task */
	private String createTask(LoggedInUser user, String projectId, String title, String assigneeId) throws Exception {
		String assignee = assigneeId == null ? "null" : "\"" + assigneeId + "\"";
		String body = mockMvc.perform(as(user, post("/api/projects/" + projectId + "/tasks"), """
				{"title": "%s", "assigneeId": %s}""".formatted(title, assignee)))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.id");
	}

}

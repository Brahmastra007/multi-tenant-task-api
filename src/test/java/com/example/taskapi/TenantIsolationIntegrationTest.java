package com.example.taskapi;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Organization B must not be able to change, or even detect, anything of organization A. Each test checks
 * the response and then, as A, that A's data is unchanged: a 404 alone doesn't prove nothing was written.
 * (Reads across tenants are covered in the Project/Task controller tests.)
 */
class TenantIsolationIntegrationTest extends AbstractIntegrationTest {

	@Test
	void otherOrganizationCannotUpdateOrDeleteATask() throws Exception {
		LoggedInUser adminA = registerNewOrganization();
		LoggedInUser adminB = registerNewOrganization();
		String taskOfA = createTask(adminA, createProject(adminA, "Website"), "Write copy", null);

		mockMvc.perform(as(adminB, put("/api/tasks/" + taskOfA), """
				{"title": "Hijacked", "status": "DONE"}"""))
				.andExpect(status().isNotFound());
		mockMvc.perform(as(adminB, delete("/api/tasks/" + taskOfA)))
				.andExpect(status().isNotFound());

		mockMvc.perform(as(adminA, get("/api/tasks/" + taskOfA)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("Write copy"))
				.andExpect(jsonPath("$.status").value("TODO"));
	}

	@Test
	void otherOrganizationCannotDeleteAUser() throws Exception {
		LoggedInUser adminA = registerNewOrganization();
		LoggedInUser adminB = registerNewOrganization();
		String email = uniqueEmail();
		String memberOfA = createUser(adminA, email, "USER");

		mockMvc.perform(as(adminB, delete("/api/users/" + memberOfA)))
				.andExpect(status().isNotFound());

		login(email, PASSWORD); // still exists: login would fail with 401 otherwise
	}

	@Test
	void anotherOrganizationsIdLooksExactlyLikeAnIdThatDoesNotExist() throws Exception {
		LoggedInUser adminA = registerNewOrganization();
		LoggedInUser adminB = registerNewOrganization();
		String taskOfA = createTask(adminA, createProject(adminA, "Website"), "Write copy", null);
		UUID missing = UUID.randomUUID();

		// Same status, same message pattern: B can't tell "exists elsewhere" from "doesn't exist"
		mockMvc.perform(as(adminB, get("/api/tasks/" + taskOfA)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Task with id [" + taskOfA + "] not found"));
		mockMvc.perform(as(adminB, get("/api/tasks/" + missing)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.message").value("Task with id [" + missing + "] not found"));
	}

	@Test
	void reassigningATaskToAnotherOrganizationsUserIs400AndChangesNothing() throws Exception {
		LoggedInUser adminA = registerNewOrganization();
		LoggedInUser adminB = registerNewOrganization();
		String taskOfA = createTask(adminA, createProject(adminA, "Website"), "Write copy", adminA.id().toString());

		mockMvc.perform(as(adminA, put("/api/tasks/" + taskOfA), """
				{"title": "Changed", "status": "DONE", "assigneeId": "%s"}""".formatted(adminB.id())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message")
						.value("Assignee [" + adminB.id() + "] is not a user of your organization"));

		// Nothing was applied, not even the valid title and status: TaskService checks the assignee first
		mockMvc.perform(as(adminA, get("/api/tasks/" + taskOfA)))
				.andExpect(jsonPath("$.title").value("Write copy"))
				.andExpect(jsonPath("$.status").value("TODO"))
				.andExpect(jsonPath("$.assigneeId").value(adminA.id().toString()));
	}

}

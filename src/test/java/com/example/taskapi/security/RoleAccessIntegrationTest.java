package com.example.taskapi.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

/**
 * Role rules with real accounts: an ADMIN creates the members, who log in with a password, and act on
 * real projects and tasks of their organization. (AuthSecurityIntegrationTest checks the same rules with
 * made-up tokens; this shows they hold end to end, and that a refused request changes nothing.)
 */
class RoleAccessIntegrationTest extends AbstractIntegrationTest {

	@Test
	void userCanCreateAndEditButNotDelete() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		LoggedInUser user = newMember(admin, "USER");

		String projectId = createProject(user, "Created by a USER");
		String taskId = createTask(user, projectId, "Write copy", user.id().toString());
		mockMvc.perform(as(user, put("/api/tasks/" + taskId), """
				{"title": "Write copy", "status": "IN_PROGRESS"}"""))
				.andExpect(status().isOk());

		mockMvc.perform(as(user, delete("/api/tasks/" + taskId)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("Access denied"))
				.andExpect(jsonPath("$.path").value("/api/tasks/" + taskId));
		mockMvc.perform(as(user, delete("/api/projects/" + projectId)))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.message").value("Access denied"));

		// Refused before reaching the controller: both still exist
		mockMvc.perform(as(user, get("/api/tasks/" + taskId))).andExpect(status().isOk());
		mockMvc.perform(as(user, get("/api/projects/" + projectId))).andExpect(status().isOk());
	}

	@Test
	void managerCanDeleteTasksAndProjects() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		LoggedInUser manager = newMember(admin, "MANAGER");
		String projectId = createProject(admin, "Website");
		String taskId = createTask(admin, projectId, "Write copy", null);

		mockMvc.perform(as(manager, delete("/api/tasks/" + taskId))).andExpect(status().isNoContent());
		mockMvc.perform(as(manager, delete("/api/projects/" + projectId))).andExpect(status().isNoContent());
		mockMvc.perform(as(admin, get("/api/projects/" + projectId))).andExpect(status().isNotFound());
	}

	@Test
	void adminDeletingAProjectAlsoRemovesItsTasks() throws Exception {
		LoggedInUser admin = registerNewOrganization();
		String projectId = createProject(admin, "Website");
		String taskId = createTask(admin, projectId, "Write copy", null);

		mockMvc.perform(as(admin, delete("/api/projects/" + projectId))).andExpect(status().isNoContent());
		mockMvc.perform(as(admin, get("/api/tasks/" + taskId))).andExpect(status().isNotFound());
	}

	/** Creates a member with the given role in the admin's organization and logs them in. */
	private LoggedInUser newMember(LoggedInUser admin, String role) throws Exception {
		String email = uniqueEmail();
		createUser(admin, email, role);
		return login(email, PASSWORD);
	}

}

package com.example.taskapi.config;

import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.taskapi.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;

/** The generated OpenAPI document (what Swagger UI displays). */
class OpenApiDocsIntegrationTest extends AbstractIntegrationTest {

	@Test
	void apiDocsArePublicAndDescribeEndpointsAndBearerAuth() throws Exception {
		// No token: SecurityConfig permits the docs URLs
		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.paths['/api/projects'].get").exists())
				.andExpect(jsonPath("$.paths['/api/projects/{projectId}/tasks'].post").exists())
				.andExpect(jsonPath("$.paths['/api/tasks/{id}'].put").exists())
				.andExpect(jsonPath("$.paths['/api/users'].post").exists())
				// OpenApiConfig: the Bearer scheme behind Swagger UI's "Authorize" button, required by default
				.andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
				.andExpect(jsonPath("$.security[0].bearerAuth").exists())
				// AuthController's empty @SecurityRequirements: login needs no token
				.andExpect(jsonPath("$.paths['/api/auth/login'].post.security").value(empty()))
				// @ParameterObject: page, size and sort as separate query parameters
				.andExpect(jsonPath("$.paths['/api/projects'].get.parameters[?(@.name == 'size')]").exists());
	}

}

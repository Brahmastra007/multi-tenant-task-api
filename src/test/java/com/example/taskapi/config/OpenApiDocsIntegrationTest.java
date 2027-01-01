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

	@Test
	void controllersDocumentTagsSummariesAndErrorResponses() throws Exception {
		String getProject = "$.paths['/api/projects/{id}'].get";
		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				// @Tag / @Operation
				.andExpect(jsonPath("$.tags[?(@.name == 'Projects')].description").exists())
				.andExpect(jsonPath(getProject + ".tags[0]").value("Projects"))
				.andExpect(jsonPath(getProject + ".summary").value("Get a project"))
				// The explicit 200 keeps its body from the return type (springdoc drops the 200 if it isn't declared)
				.andExpect(jsonPath(getProject + ".responses['200'].content['application/json'].schema['$ref']")
						.value("#/components/schemas/ProjectResponse"))
				// Method-level 404 and class-level 401, both given the ErrorResponse body by OpenApiConfig
				.andExpect(jsonPath(getProject + ".responses['404'].content['application/json'].schema['$ref']")
						.value("#/components/schemas/ErrorResponse"))
				.andExpect(jsonPath(getProject + ".responses['401'].content['application/json'].schema['$ref']")
						.value("#/components/schemas/ErrorResponse"))
				.andExpect(jsonPath("$.components.schemas.ErrorResponse.properties.fieldErrors").exists())
				// UserController's class-level 403 reaches every method; the public register endpoint has no 401
				.andExpect(jsonPath("$.paths['/api/users/{id}'].delete.responses['403']").exists())
				.andExpect(jsonPath("$.paths['/api/auth/register'].post.responses['401']").doesNotExist());
	}

}

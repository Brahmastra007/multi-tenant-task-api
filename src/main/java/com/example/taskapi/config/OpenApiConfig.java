package com.example.taskapi.config;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

import com.example.taskapi.dto.ErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * API description for springdoc (Swagger UI at /swagger-ui.html, JSON at /v3/api-docs). Declares the
 * Bearer JWT scheme, so Swagger UI shows an "Authorize" button, and requires it on every endpoint
 * unless an endpoint opts out (AuthController does).
 */
@Configuration(proxyBeanMethods = false)
@OpenAPIDefinition(
		info = @Info(title = "Multi-Tenant Task API", version = "v1"),
		security = @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH))
@SecurityScheme(name = OpenApiConfig.BEARER_AUTH, type = SecuritySchemeType.HTTP, scheme = "bearer",
		bearerFormat = "JWT")
public class OpenApiConfig {

	static final String BEARER_AUTH = "bearerAuth";

	private static final String ERROR_SCHEMA_REF = "#/components/schemas/ErrorResponse";

	/**
	 * Every error response (4xx/5xx) gets the ErrorResponse body, as it does at runtime (GlobalExceptionHandler,
	 * SecurityErrorHandler). So controllers' @ApiResponse annotations need only a code and a description.
	 */
	@Bean
	OpenApiCustomizer errorResponseBodies() {
		return openApi -> {
			// Adds the ErrorResponse and FieldError schemas under components/schemas
			ModelConverters.getInstance().readAll(ErrorResponse.class).forEach(openApi.getComponents()::addSchemas);
			Content errorBody = new Content().addMediaType(APPLICATION_JSON_VALUE,
					new MediaType().schema(new Schema<>().$ref(ERROR_SCHEMA_REF)));
			openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> operation
					.getResponses().forEach((code, response) -> {
						if (code.startsWith("4") || code.startsWith("5")) {
							response.setContent(errorBody);
						}
					})));
		};
	}

}

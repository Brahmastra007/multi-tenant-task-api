package com.example.taskapi.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Body of create (POST) and full update (PUT). No organization id: it always comes from the tenant context. */
public record ProjectRequest(
		@NotBlank @Size(max = 255) String name,
		@Size(max = 5000) String description) {
}

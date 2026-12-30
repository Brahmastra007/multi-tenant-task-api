package com.example.taskapi.dto;

import com.example.taskapi.domain.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * An admin adding a member to their own organization. No org id: the new user always joins the
 * admin's organization (from the tenant context).
 *
 * @param password initial password, to be passed on to the new user
 */
public record CreateUserRequest(
		@NotBlank @Email @Size(max = 255) String email,
		// BCrypt only uses the first 72 bytes of a password
		@NotBlank @Size(min = 8, max = 72) String password,
		@NotNull Role role) {
}

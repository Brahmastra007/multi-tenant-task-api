package com.example.taskapi.controller;

import com.example.taskapi.dto.AuthResponse;
import com.example.taskapi.dto.LoginRequest;
import com.example.taskapi.dto.RefreshRequest;
import com.example.taskapi.dto.RegisterRequest;
import com.example.taskapi.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Public endpoints (see SecurityConfig): they hand out the tokens every other endpoint requires. */
// Empty = no token needed; overrides OpenApiConfig's default in the API docs only (access is still SecurityConfig's job)
@SecurityRequirements
@Tag(name = "Auth", description = "Sign up and get tokens. Send the access token as \"Authorization: Bearer <token>\".")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

	private final AuthService authService;

	@Operation(summary = "Register an organization",
			description = "Creates a new organization with you as its first ADMIN, and logs you in.")
	@ApiResponse(responseCode = "400", description = "Invalid request body")
	@ApiResponse(responseCode = "409", description = "Email is already registered")
	@PostMapping("/register")
	@ResponseStatus(HttpStatus.CREATED)
	public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
		return authService.register(request);
	}

	@Operation(summary = "Log in")
	@ApiResponse(responseCode = "200", description = "New access and refresh tokens")
	@ApiResponse(responseCode = "400", description = "Invalid request body")
	@ApiResponse(responseCode = "401", description = "Wrong email or password")
	@PostMapping("/login")
	public AuthResponse login(@Valid @RequestBody LoginRequest request) {
		return authService.login(request);
	}

	@Operation(summary = "Refresh tokens", description = "Trades a refresh token for a new pair of tokens.")
	@ApiResponse(responseCode = "200", description = "New access and refresh tokens")
	@ApiResponse(responseCode = "400", description = "Invalid request body")
	@ApiResponse(responseCode = "401", description = "Invalid or expired refresh token, or the user no longer exists")
	@PostMapping("/refresh")
	public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
		return authService.refresh(request);
	}

}

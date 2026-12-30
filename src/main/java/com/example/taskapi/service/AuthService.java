package com.example.taskapi.service;

import com.example.taskapi.domain.Organization;
import com.example.taskapi.domain.Role;
import com.example.taskapi.domain.User;
import com.example.taskapi.dto.AuthResponse;
import com.example.taskapi.dto.LoginRequest;
import com.example.taskapi.dto.RefreshRequest;
import com.example.taskapi.dto.RegisterRequest;
import com.example.taskapi.exception.DuplicateResourceException;
import com.example.taskapi.exception.InvalidTokenException;
import com.example.taskapi.repository.UserRepository;
import com.example.taskapi.security.JwtProperties;
import com.example.taskapi.security.JwtTokenProvider;
import com.example.taskapi.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registration, login and token refresh. Every method returns a fresh access + refresh token pair. */
@Service
@RequiredArgsConstructor
public class AuthService {

	private final OrganizationService organizationService;
	private final UserService userService;
	private final UserRepository userRepository;
	private final AuthenticationManager authenticationManager;
	private final JwtTokenProvider tokenProvider;
	private final JwtProperties jwtProperties;

	/**
	 * Creates a new organization with the registering user as its first ADMIN, in one transaction.
	 * The email check runs again inside createInOrganization; this early one avoids creating (and
	 * rolling back) an organization for a duplicate email.
	 */
	@Transactional
	public AuthResponse register(RegisterRequest request) {
		if (userRepository.existsByEmail(UserService.normalizeEmail(request.email()))) {
			throw new DuplicateResourceException("Email is already registered");
		}

		Organization organization = organizationService.create(request.organizationName());
		User user = userService.createInOrganization(organization.getId(), request.email(), request.password(),
				Role.ADMIN);

		return issueTokens(UserPrincipal.from(user));
	}

	/** @throws org.springframework.security.authentication.BadCredentialsException (401) on a wrong email or password */
	public AuthResponse login(LoginRequest request) {
		Authentication authentication = authenticationManager.authenticate(
				UsernamePasswordAuthenticationToken.unauthenticated(UserService.normalizeEmail(request.email()),
						request.password()));
		return issueTokens((UserPrincipal) authentication.getPrincipal());
	}

	/** Re-reads the user, so a deleted user or a changed role takes effect at the next refresh. */
	@Transactional(readOnly = true)
	public AuthResponse refresh(RefreshRequest request) {
		UserPrincipal claims = tokenProvider.parseRefreshToken(request.refreshToken());
		User user = userRepository.findByIdAndOrganizationId(claims.id(), claims.organizationId())
				.orElseThrow(() -> new InvalidTokenException("User no longer exists"));
		return issueTokens(UserPrincipal.from(user));
	}

	private AuthResponse issueTokens(UserPrincipal user) {
		return AuthResponse.bearer(
				tokenProvider.generateAccessToken(user),
				tokenProvider.generateRefreshToken(user),
				jwtProperties.accessTokenTtl().toSeconds());
	}

}

package com.example.taskapi.security;

import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** The user authenticated by JwtAuthenticationFilter for the request on the current thread. */
public final class CurrentUser {

	private CurrentUser() {
	}

	/** Empty when nobody is logged in (anonymous request, e.g. registration). */
	public static Optional<UserPrincipal> find() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		// instanceof is false for null and for anonymous requests (principal "anonymousUser")
		if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal) {
			return Optional.of(principal);
		}
		return Optional.empty();
	}

	/** Throws like TenantContext.get(): service code behind a protected endpoint always has a user. */
	public static UUID id() {
		return find()
				.orElseThrow(() -> new IllegalStateException("No authenticated user"))
				.id();
	}

}

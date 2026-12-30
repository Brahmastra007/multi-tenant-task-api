package com.example.taskapi.service;

import com.example.taskapi.domain.Role;
import com.example.taskapi.domain.User;
import com.example.taskapi.dto.CreateUserRequest;
import com.example.taskapi.exception.DuplicateResourceException;
import com.example.taskapi.exception.OperationNotAllowedException;
import com.example.taskapi.exception.ResourceNotFoundException;
import com.example.taskapi.repository.UserRepository;
import com.example.taskapi.security.CurrentUser;
import com.example.taskapi.security.TenantContext;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User management within the current organization (ADMIN only, enforced by SecurityConfig).
 * Registration and login live in AuthService, but share {@link #createInOrganization} and {@link #normalizeEmail}.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;

	/** An admin adds a member to their own organization; the role comes from the request. */
	@Transactional
	public User create(CreateUserRequest request) {
		return createInOrganization(TenantContext.get(), request.email(), request.password(), request.role());
	}

	/**
	 * Package-private: also used by registration, which runs before any tenant context exists.
	 * Not annotated: both callers are already @Transactional, and this call joins their transaction.
	 *
	 * @throws DuplicateResourceException if the email is used in any organization (emails are globally unique)
	 */
	User createInOrganization(UUID organizationId, String email, String rawPassword, Role role) {
		String normalizedEmail = normalizeEmail(email);
		if (userRepository.existsByEmail(normalizedEmail)) {
			throw new DuplicateResourceException("Email is already registered");
		}
		User user = new User();
		user.setOrganizationId(organizationId);
		user.setEmail(normalizedEmail);
		user.setPasswordHash(passwordEncoder.encode(rawPassword));
		user.setRole(role);
		return userRepository.save(user);
	}

	public Page<User> findAll(Pageable pageable) {
		return userRepository.findAllByOrganizationId(TenantContext.get(), pageable);
	}

	/**
	 * Tasks assigned to the user become unassigned (ON DELETE SET NULL).
	 * Self-deletion is refused: whoever deletes is another admin, so every organization keeps at least one.
	 */
	@Transactional
	public void delete(UUID id) {
		if (id.equals(CurrentUser.id())) {
			throw new OperationNotAllowedException("You cannot delete your own account");
		}
		User user = userRepository.findByIdAndOrganizationId(id, TenantContext.get())
				.orElseThrow(() -> new ResourceNotFoundException("User", id));
		userRepository.delete(user);
	}

	/**
	 * Emails are case-insensitive, so store and look them up in lower case. No trim needed: @Email already
	 * rejects surrounding spaces. Locale.ROOT: in some locales (e.g. Turkish) "I".toLowerCase() is not "i".
	 */
	static String normalizeEmail(String email) {
		return email.toLowerCase(Locale.ROOT);
	}

}

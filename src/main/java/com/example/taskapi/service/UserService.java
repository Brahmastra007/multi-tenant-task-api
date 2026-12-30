package com.example.taskapi.service;

import com.example.taskapi.domain.User;
import com.example.taskapi.exception.OperationNotAllowedException;
import com.example.taskapi.exception.ResourceNotFoundException;
import com.example.taskapi.repository.UserRepository;
import com.example.taskapi.security.CurrentUser;
import com.example.taskapi.security.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User management within the current organization (ADMIN only, enforced by SecurityConfig).
 * Registration and login live in AuthService.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

	private final UserRepository userRepository;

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

}

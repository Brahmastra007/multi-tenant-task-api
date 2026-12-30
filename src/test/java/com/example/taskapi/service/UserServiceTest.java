package com.example.taskapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.taskapi.domain.Role;
import com.example.taskapi.domain.User;
import com.example.taskapi.dto.CreateUserRequest;
import com.example.taskapi.exception.DuplicateResourceException;
import com.example.taskapi.exception.OperationNotAllowedException;
import com.example.taskapi.exception.ResourceNotFoundException;
import com.example.taskapi.repository.UserRepository;
import com.example.taskapi.security.TenantContext;
import com.example.taskapi.security.UserPrincipal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

	private static final UUID ORG_A = UUID.randomUUID();
	private static final UUID ADMIN_ID = UUID.randomUUID();

	@Mock
	private UserRepository userRepository;

	@Mock
	private PasswordEncoder passwordEncoder;

	@InjectMocks
	private UserService userService;

	/** What JwtAuthenticationFilter does for a real request: tenant + logged-in admin. */
	@BeforeEach
	void loginAsAdminOfOrgA() {
		TenantContext.set(ORG_A);
		var admin = new UserPrincipal(ADMIN_ID, ORG_A, "admin@a.example", null, Role.ADMIN);
		SecurityContextHolder.getContext().setAuthentication(
				UsernamePasswordAuthenticationToken.authenticated(admin, null, admin.getAuthorities()));
	}

	@AfterEach
	void logout() {
		TenantContext.clear();
		SecurityContextHolder.clearContext();
	}

	@Test
	void createAddsUserToAdminsOrganizationWithHashedPasswordAndRequestedRole() {
		when(userRepository.existsByEmail("new.member@a.example")).thenReturn(false);
		when(passwordEncoder.encode("initial-password")).thenReturn("hashed");
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		User created = userService.create(
				new CreateUserRequest("New.Member@A.example", "initial-password", Role.MANAGER));

		assertThat(created.getOrganizationId()).isEqualTo(ORG_A);
		assertThat(created.getEmail()).isEqualTo("new.member@a.example");
		assertThat(created.getPasswordHash()).isEqualTo("hashed");
		assertThat(created.getRole()).isEqualTo(Role.MANAGER);
	}

	@Test
	void createRejectsEmailUsedInAnyOrganization() {
		when(userRepository.existsByEmail("taken@b.example")).thenReturn(true);

		assertThatThrownBy(() -> userService.create(new CreateUserRequest("taken@b.example", "initial-password", Role.USER)))
				.isInstanceOf(DuplicateResourceException.class);
		verify(userRepository, never()).save(any());
	}

	@Test
	void findAllListsOnlyCurrentOrganizationsUsers() {
		var pageable = PageRequest.of(0, 20);
		Page<User> page = new PageImpl<>(List.of());
		when(userRepository.findAllByOrganizationId(ORG_A, pageable)).thenReturn(page);

		assertThat(userService.findAll(pageable)).isSameAs(page);
	}

	@Test
	void adminCanDeleteAnotherUserOfTheOrganization() {
		User colleague = user(UUID.randomUUID());
		when(userRepository.findByIdAndOrganizationId(colleague.getId(), ORG_A)).thenReturn(Optional.of(colleague));

		userService.delete(colleague.getId());

		verify(userRepository).delete(colleague);
	}

	@Test
	void adminCannotDeleteThemselves() {
		assertThatThrownBy(() -> userService.delete(ADMIN_ID)).isInstanceOf(OperationNotAllowedException.class);
		verify(userRepository, never()).delete(any());
	}

	@Test
	void otherTenantsUserIsNotFoundAndNotDeleted() {
		UUID userOfB = UUID.randomUUID();
		when(userRepository.findByIdAndOrganizationId(userOfB, ORG_A)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> userService.delete(userOfB)).isInstanceOf(ResourceNotFoundException.class);
		verify(userRepository, never()).delete(any());
	}

	private static User user(UUID id) {
		User user = new User();
		ReflectionTestUtils.setField(user, "id", id);
		user.setOrganizationId(ORG_A);
		user.setRole(Role.USER);
		return user;
	}

}

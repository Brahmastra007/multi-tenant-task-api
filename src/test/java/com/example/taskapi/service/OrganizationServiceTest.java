package com.example.taskapi.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.example.taskapi.domain.Organization;
import com.example.taskapi.repository.OrganizationRepository;
import com.example.taskapi.security.TenantContext;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrganizationServiceTest {

	@Mock
	private OrganizationRepository organizationRepository;

	@InjectMocks
	private OrganizationService organizationService;

	@AfterEach
	void clearTenant() {
		TenantContext.clear();
	}

	@Test
	void createTrimsName() {
		when(organizationRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

		assertThat(organizationService.create("  Acme  ").getName()).isEqualTo("Acme");
	}

	@Test
	void getCurrentLoadsTheTenantContextsOrganization() {
		UUID orgId = UUID.randomUUID();
		Organization organization = new Organization();
		TenantContext.set(orgId);
		when(organizationRepository.findById(orgId)).thenReturn(Optional.of(organization));

		assertThat(organizationService.getCurrent()).isSameAs(organization);
	}

	@Test
	void getCurrentWithoutTenantContextFails() {
		assertThatThrownBy(organizationService::getCurrent).isInstanceOf(IllegalStateException.class);
	}

}

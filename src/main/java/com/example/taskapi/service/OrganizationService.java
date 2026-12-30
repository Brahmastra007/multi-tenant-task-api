package com.example.taskapi.service;

import com.example.taskapi.domain.Organization;
import com.example.taskapi.exception.ResourceNotFoundException;
import com.example.taskapi.repository.OrganizationRepository;
import com.example.taskapi.security.TenantContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Organizations (tenants). There is no lookup by arbitrary id: a caller can only see their own organization. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrganizationService {

	private final OrganizationRepository organizationRepository;

	/** Called during registration, before any tenant context exists. */
	@Transactional
	public Organization create(String name) {
		Organization organization = new Organization();
		organization.setName(name.trim());
		return organizationRepository.save(organization);
	}

	public Organization getCurrent() {
		UUID organizationId = TenantContext.get();
		return organizationRepository.findById(organizationId)
				.orElseThrow(() -> new ResourceNotFoundException("Organization", organizationId));
	}

}

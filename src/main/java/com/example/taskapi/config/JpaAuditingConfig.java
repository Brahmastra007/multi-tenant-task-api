package com.example.taskapi.config;

import com.example.taskapi.security.CurrentUser;
import com.example.taskapi.security.UserPrincipal;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Turns on automatic created_at / updated_at / created_by population.
 * Kept out of the main class so web-only test slices don't need JPA.
 */
@Configuration(proxyBeanMethods = false)
@EnableJpaAuditing(auditorAwareRef = "auditorAware")
public class JpaAuditingConfig {

	/** Supplies created_by: the authenticated user's id, or empty (anonymous, e.g. during registration). */
	@Bean
	AuditorAware<UUID> auditorAware() {
		return () -> CurrentUser.find().map(UserPrincipal::id);
	}

}

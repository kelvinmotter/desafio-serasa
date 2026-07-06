package com.desafio.transporte.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Habilita o JPA Auditing, responsável por popular {@code createdAt}/{@code updatedAt}
 * em {@link com.desafio.transporte.common.entity.BaseEntity}.
 */
@Configuration
@EnableJpaAuditing
public class JpaConfig {
}

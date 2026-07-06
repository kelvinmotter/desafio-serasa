package com.desafio.transporte.ingestion.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Configuração da ingestão: habilita os parâmetros de estabilização e de autenticação/idempotência
 * (feature extras), e provê o executor dedicado que roda a estabilização/persistência fora da thread
 * da requisição (mantendo o 202 rápido).
 */
@Configuration
@EnableConfigurationProperties({StabilizationProperties.class, IngestionSecurityProperties.class})
public class IngestionConfig {

    /** Executor dedicado à estabilização assíncrona — isola o trabalho de negócio do caminho do 202. */
    @Bean(name = "ingestionExecutor")
    public Executor ingestionExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("ingestion-");
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(1000);
        executor.initialize();
        return executor;
    }
}

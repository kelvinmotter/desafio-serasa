package com.desafio.transporte.ingestion.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Parâmetros da autenticação de balança e da idempotência na ingestão (feature {@code extras}).
 * Mapeia o prefixo {@code ingestion.auth}. Justificativa dos defaults em {@code specs/extras/plan.md}.
 *
 * @param cacheTtl      TTL do cache Redis de {@code apiKey} por balança (auth) — janela aceita de
 *                      "chave revogada ainda válida" após um update/delete (best-effort, ver plan.md)
 * @param idempotencyTtl janela de deduplicação do header {@code Idempotency-Key} — curta o
 *                       suficiente para não reter memória, generosa o bastante para cobrir o retry
 *                       de uma falha de rede pontual do ESP32 (leituras a cada 100ms)
 */
@ConfigurationProperties(prefix = "ingestion.auth")
public record IngestionSecurityProperties(Duration cacheTtl, Duration idempotencyTtl) {

    public IngestionSecurityProperties {
        if (cacheTtl == null || cacheTtl.isNegative() || cacheTtl.isZero()) {
            throw new IllegalArgumentException("ingestion.auth.cache-ttl deve ser positivo");
        }
        if (idempotencyTtl == null || idempotencyTtl.isNegative() || idempotencyTtl.isZero()) {
            throw new IllegalArgumentException("ingestion.auth.idempotency-ttl deve ser positivo");
        }
    }
}

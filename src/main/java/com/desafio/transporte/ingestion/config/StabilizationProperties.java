package com.desafio.transporte.ingestion.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * Parâmetros configuráveis do algoritmo de estabilização (Opção A: janela de N leituras dentro de
 * uma tolerância ε) e do buffer Redis. Mapeia o prefixo {@code ingestion.stabilization} do
 * {@code application.yml}. Manter explícito e configurável é exigência das business-rules; a
 * justificativa dos defaults e as alternativas (desvio-padrão, EWMA) estão no {@code plan.md}.
 *
 * @param window    número de leituras (N) consideradas na janela deslizante
 * @param tolerance amplitude máxima (ε, em toneladas) para a janela ser considerada estável
 * @param ttl       expiração do buffer sem novas leituras (caminhão saiu da balança)
 * @param lockTtl   expiração do marcador atômico de "pesagem consumida" — <b>independente</b> do
 *                  {@code ttl} do buffer. Governa a supressão de dupla persistência e, sobretudo, o
 *                  prazo até uma finalização que falhou ser re-tentada. Precisa ser <b>maior que a
 *                  latência máxima da finalização</b>: se expirar durante um {@code finalizar()} lento,
 *                  duas execuções concorrentes poderiam entrar (a constraint UNIQUE e o {@code existsBy}
 *                  ainda barram a dupla persistência, mas é desperdício).
 */
@ConfigurationProperties(prefix = "ingestion.stabilization")
public record StabilizationProperties(
        int window,
        BigDecimal tolerance,
        Duration ttl,
        Duration lockTtl
) {
}

package com.desafio.transporte.pricing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * Parâmetros configuráveis da curva de margem de lucro por escassez (feature pricing). Mapeia o
 * prefixo {@code pricing.margin} do {@code application.yml}. A margem interpola linearmente entre
 * um limiar de escassez ({@code scarceThreshold} → {@code maxPercent}) e um de abundância
 * ({@code abundantThreshold} → {@code minPercent}), com clamp em {@code [minPercent, maxPercent]}.
 *
 * <p>A validação é <b>cross-field</b> e roda no <b>bind</b> (subida da aplicação): config incoerente
 * (escasso ≥ abundante, min &gt; max, percentuais fora de [0,100]) faz o contexto falhar
 * explicitamente, em vez de gerar cotações sem sentido em runtime.
 *
 * @param scarceThreshold   estoque (toneladas) em que a margem satura no máximo; {@code ≥ 0}
 * @param abundantThreshold estoque (toneladas) em que a margem satura no mínimo; {@code > escasso}
 * @param minPercent         margem mínima em % (ex.: {@code 5}); {@code 0 ≤ min ≤ max}
 * @param maxPercent         margem máxima em % (ex.: {@code 20}); {@code ≤ 100}
 */
@ConfigurationProperties(prefix = "pricing.margin")
public record MarginProperties(
        BigDecimal scarceThreshold,
        BigDecimal abundantThreshold,
        BigDecimal minPercent,
        BigDecimal maxPercent
) {
    private static final BigDecimal CEM = new BigDecimal("100");

    public MarginProperties {
        requireNonNegative(scarceThreshold, "scarceThreshold");
        requireNonNegative(abundantThreshold, "abundantThreshold");
        requirePercentage(minPercent, "minPercent");
        requirePercentage(maxPercent, "maxPercent");
        if (scarceThreshold.compareTo(abundantThreshold) >= 0) {
            throw new IllegalArgumentException(
                    "pricing.margin: scarceThreshold (%s) deve ser MENOR que abundantThreshold (%s)"
                            .formatted(scarceThreshold, abundantThreshold));
        }
        if (minPercent.compareTo(maxPercent) > 0) {
            throw new IllegalArgumentException(
                    "pricing.margin: minPercent (%s) não pode ser maior que maxPercent (%s)"
                            .formatted(minPercent, maxPercent));
        }
    }

    private static void requireNonNegative(BigDecimal valor, String nome) {
        if (valor == null) {
            throw new IllegalArgumentException("pricing.margin: " + nome + " é obrigatório");
        }
        if (valor.signum() < 0) {
            throw new IllegalArgumentException("pricing.margin: " + nome + " não pode ser negativo (" + valor + ")");
        }
    }

    private static void requirePercentage(BigDecimal valor, String nome) {
        if (valor == null) {
            throw new IllegalArgumentException("pricing.margin: " + nome + " é obrigatório");
        }
        if (valor.signum() < 0 || valor.compareTo(CEM) > 0) {
            throw new IllegalArgumentException("pricing.margin: " + nome + " deve estar em [0,100] (" + valor + ")");
        }
    }
}

package com.desafio.transporte.pricing.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Configuração da feature de precificação: habilita os parâmetros da curva de margem
 * ({@link MarginProperties}), cuja validação cross-field roda no bind (falha explícita no startup se
 * a config for incoerente).
 */
@Configuration
@EnableConfigurationProperties(MarginProperties.class)
public class PricingConfig {
}

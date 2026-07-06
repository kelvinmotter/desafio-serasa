package com.desafio.transporte.pricing.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Valida o binding e a validação cross-field de {@link MarginProperties}: config coerente sobe e é
 * lida corretamente; config incoerente (escasso ≥ abundante, min &gt; max, percentual fora de faixa)
 * faz o contexto FALHAR no startup — não é adiada para a primeira cotação.
 */
class MarginPropertiesTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(PricingConfig.class);

    @Test
    void configCoerenteSobeEEhLida() {
        runner.withPropertyValues(
                        "pricing.margin.scarce-threshold=50",
                        "pricing.margin.abundant-threshold=500",
                        "pricing.margin.min-percent=5",
                        "pricing.margin.max-percent=20")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    MarginProperties p = ctx.getBean(MarginProperties.class);
                    assertThat(p.scarceThreshold()).isEqualByComparingTo("50");
                    assertThat(p.abundantThreshold()).isEqualByComparingTo("500");
                    assertThat(p.minPercent()).isEqualByComparingTo("5");
                    assertThat(p.maxPercent()).isEqualByComparingTo("20");
                });
    }

    @Test
    void escassoMaiorOuIgualAbundanteFalhaNoStartup() {
        runner.withPropertyValues(
                        "pricing.margin.scarce-threshold=500",
                        "pricing.margin.abundant-threshold=50",
                        "pricing.margin.min-percent=5",
                        "pricing.margin.max-percent=20")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void minPercentMaiorQueMaxPercentFalhaNoStartup() {
        runner.withPropertyValues(
                        "pricing.margin.scarce-threshold=50",
                        "pricing.margin.abundant-threshold=500",
                        "pricing.margin.min-percent=25",
                        "pricing.margin.max-percent=20")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void percentualForaDeFaixaFalhaNoStartup() {
        runner.withPropertyValues(
                        "pricing.margin.scarce-threshold=50",
                        "pricing.margin.abundant-threshold=500",
                        "pricing.margin.min-percent=5",
                        "pricing.margin.max-percent=150")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void propriedadeObrigatoriaAusenteFalhaNoStartup() {
        // omite min-percent/max-percent → bind null → validação de obrigatório dispara no startup
        runner.withPropertyValues(
                        "pricing.margin.scarce-threshold=50",
                        "pricing.margin.abundant-threshold=500")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void thresholdNegativoFalhaNoStartup() {
        runner.withPropertyValues(
                        "pricing.margin.scarce-threshold=-1",
                        "pricing.margin.abundant-threshold=500",
                        "pricing.margin.min-percent=5",
                        "pricing.margin.max-percent=20")
                .run(ctx -> assertThat(ctx).hasFailed());
    }
}

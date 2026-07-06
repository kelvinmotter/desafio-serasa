package com.desafio.transporte.ingestion.component;

import com.desafio.transporte.ingestion.config.StabilizationProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testes unitários puros (sem Spring) do critério de estabilização Opção A. Cobre os limites:
 * janela insuficiente, janela estável dentro de ε, oscilação acima de ε, reset por outlier e a
 * mediana como peso estabilizado (N par e ímpar).
 */
class ToleranceWindowStabilizationStrategyTest {

    private ToleranceWindowStabilizationStrategy strategy(int window, String tolerance) {
        StabilizationProperties props =
                new StabilizationProperties(window, new BigDecimal(tolerance), Duration.ofSeconds(2), Duration.ofSeconds(2));
        return new ToleranceWindowStabilizationStrategy(props);
    }

    @Test
    void janelaComMenosQueNLeiturasNaoEstabiliza() {
        Optional<BigDecimal> r = strategy(4, "0.05")
                .evaluate(List.of(new BigDecimal("10.00"), new BigDecimal("10.01")));

        assertThat(r).isEmpty();
    }

    @Test
    void janelaDentroDaToleranciaEstabilizaNaMediana() {
        // 4 leituras, amplitude 0.03 ≤ ε(0.05) → estável; mediana = média dos dois centrais
        Optional<BigDecimal> r = strategy(4, "0.05").evaluate(List.of(
                new BigDecimal("20.00"), new BigDecimal("20.01"),
                new BigDecimal("20.02"), new BigDecimal("20.03")));

        assertThat(r).isPresent();
        assertThat(r.get()).isEqualByComparingTo("20.015");
    }

    @Test
    void oscilacaoAcimaDaToleranciaNaoEstabiliza() {
        // amplitude 0.20 > ε(0.05)
        Optional<BigDecimal> r = strategy(4, "0.05").evaluate(List.of(
                new BigDecimal("20.00"), new BigDecimal("20.20"),
                new BigDecimal("20.05"), new BigDecimal("20.10")));

        assertThat(r).isEmpty();
    }

    @Test
    void outlierNaJanelaImpedeEstabilizacao() {
        // uma leitura muito fora → amplitude estoura a tolerância
        Optional<BigDecimal> r = strategy(5, "0.05").evaluate(List.of(
                new BigDecimal("15.00"), new BigDecimal("15.01"), new BigDecimal("15.02"),
                new BigDecimal("18.50"), new BigDecimal("15.01")));

        assertThat(r).isEmpty();
    }

    @Test
    void usaApenasAsUltimasNLeiturasEmJanelaMaior() {
        // 6 leituras; N=3 → considera só as 3 últimas (todas iguais → estável em 30.00),
        // ignorando as primeiras que oscilavam
        Optional<BigDecimal> r = strategy(3, "0.05").evaluate(List.of(
                new BigDecimal("10.00"), new BigDecimal("25.00"), new BigDecimal("40.00"),
                new BigDecimal("30.00"), new BigDecimal("30.00"), new BigDecimal("30.00")));

        assertThat(r).isPresent();
        assertThat(r.get()).isEqualByComparingTo("30.00");
    }

    @Test
    void amplitudeExatamenteIgualAToleranciaEstabiliza() {
        // fronteira: amplitude == ε(0.05) → estável (critério usa "> ε" para rejeitar)
        Optional<BigDecimal> r = strategy(3, "0.05").evaluate(List.of(
                new BigDecimal("20.00"), new BigDecimal("20.05"), new BigDecimal("20.02")));

        assertThat(r).isPresent();
    }

    @Test
    void janelaNulaNaoEstabiliza() {
        assertThat(strategy(3, "0.05").evaluate(null)).isEmpty();
    }

    @Test
    void medianaComNimparEhOValorCentral() {
        Optional<BigDecimal> r = strategy(3, "0.05").evaluate(List.of(
                new BigDecimal("12.00"), new BigDecimal("12.02"), new BigDecimal("12.01")));

        assertThat(r).isPresent();
        assertThat(r.get()).isEqualByComparingTo("12.01"); // ordenado: 12.00, 12.01, 12.02 → central 12.01
    }
}

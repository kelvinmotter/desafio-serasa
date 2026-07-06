package com.desafio.transporte.ingestion.component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Critério de estabilização do peso sobre a janela de leituras. Abstrai o algoritmo para que ele
 * seja explícito, configurável e trocável sem tocar no fluxo de ingestão/persistência: o default é a
 * Opção A (janela de N leituras dentro de tolerância ε), mas B (desvio-padrão) ou C (EWMA) podem
 * substituí-la trocando apenas a implementação injetada. Ver {@code plan.md} para os trade-offs.
 */
public interface StabilizationStrategy {

    /**
     * Avalia a janela de leituras (mais antiga → mais recente) e decide se o peso estabilizou.
     *
     * @param janela leituras recentes da balança+placa (toneladas)
     * @return o peso estabilizado, se a janela é estável; vazio se ainda instável / insuficiente
     */
    Optional<BigDecimal> evaluate(List<BigDecimal> janela);
}

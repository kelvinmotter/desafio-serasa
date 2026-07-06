package com.desafio.transporte.ingestion.service;

import java.math.BigDecimal;

/**
 * Contrato de finalização de uma pesagem estabilizada: resolve a Transação OPEN do caminhão, cria o
 * {@code WeighingRecord} (peso bruto, tara, líquido, custo-base, grão, balança, timestamp) e finaliza
 * a transação (OPEN → FINISHED). Desacopla o {@code StabilizationComponent} da persistência — a
 * implementação vive na finalização (T4.4).
 */
public interface WeighingFinalizer {

    /**
     * Finaliza a pesagem de um caminhão sobre uma balança.
     *
     * @param scaleExternalId    hash externo da balança (identifica Scale e Filial)
     * @param plate              placa normalizada do caminhão
     * @param grossStabilizedWeight peso bruto estabilizado (toneladas)
     */
    void finalize(String scaleExternalId, String plate, BigDecimal grossStabilizedWeight);
}

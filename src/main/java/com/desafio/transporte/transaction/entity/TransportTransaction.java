package com.desafio.transporte.transaction.entity;

import com.desafio.transporte.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Transação de Transporte: compra e pesagem de grãos de um tipo para um caminhão,
 * com origem (fornecedor) e destino (filial). Ciclo de vida OPEN → FINISHED | CANCELLED.
 * {@code startedAt} marca a abertura; {@code endedAt} a finalização da pesagem.
 */
@Entity
@Table(name = "transport_transaction")
@Getter
@Setter
public class TransportTransaction extends BaseEntity {

    @Column(name = "truck_id", nullable = false)
    private Long truckId;

    /**
     * Tipo de grão da transação, definido na abertura e <b>imutável</b> ({@code updatable = false}):
     * a feature de ingestão grava um <i>snapshot</i> do grão no {@code WeighingRecord} ao finalizar a
     * pesagem, e a derivação de {@code availableQuantity} soma pesos líquidos por grão de transações
     * FINISHED. Se o grão pudesse mudar depois, o snapshot dessincronizaria da agregação de estoque.
     * Hibernate nunca inclui esta coluna em UPDATEs, garantindo a imutabilidade em qualquer estado.
     */
    @Column(name = "grain_type_id", nullable = false, updatable = false)
    private Long grainTypeId;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TransactionStatus status;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;
}

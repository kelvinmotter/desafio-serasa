package com.desafio.transporte.transaction.entity;

import com.desafio.transporte.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Registro de Pesagem: resultado persistido de UMA pesagem estabilizada, vinculado 1:1 à
 * Transação de Transporte que ele finaliza (constraint UNIQUE em {@code transport_transaction_id}).
 * A pesagem é um fato histórico imutável — por isso as colunas de negócio são {@code updatable = false}.
 * O {@code netWeight} é a fonte da derivação de {@code availableQuantity} por tipo de grão.
 */
@Entity
@Table(name = "weighing_record")
@Getter
@Setter
public class WeighingRecord extends BaseEntity {

    @Column(name = "transport_transaction_id", nullable = false, updatable = false)
    private Long transportTransactionId;

    @Column(name = "scale_id", nullable = false, updatable = false)
    private Long scaleId;

    @Column(name = "grain_type_id", nullable = false, updatable = false)
    private Long grainTypeId;

    @Column(nullable = false, length = 7, updatable = false)
    private String plate;

    /** Peso bruto estabilizado (toneladas). Precision/scale casam com NUMERIC(12,3). */
    @Column(name = "gross_weight", nullable = false, precision = 12, scale = 3, updatable = false)
    private BigDecimal grossWeight;

    /** Tara do caminhão no momento da pesagem (toneladas). */
    @Column(nullable = false, precision = 12, scale = 3, updatable = false)
    private BigDecimal tare;

    /** Peso líquido = bruto − tara (toneladas). Fonte da derivação de estoque. */
    @Column(name = "net_weight", nullable = false, precision = 12, scale = 3, updatable = false)
    private BigDecimal netWeight;

    /** Custo-base da carga = peso líquido × preço de compra por tonelada do grão. */
    @Column(name = "load_cost", nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal loadCost;

    /**
     * Snapshot de precificação congelado na estabilização (feature pricing): margem aplicada em %.
     * Nullable — pesagens históricas anteriores à feature não têm snapshot. Imutável ({@code updatable = false}).
     */
    @Column(name = "applied_margin_percent", precision = 5, scale = 2, updatable = false)
    private BigDecimal appliedMarginPercent;

    /**
     * Snapshot de precificação congelado: preço de venda por tonelada = preço de compra × (1 + margem)
     * no instante da pesagem. Nullable (histórico); imutável ({@code updatable = false}).
     */
    @Column(name = "selling_price_per_ton", precision = 15, scale = 2, updatable = false)
    private BigDecimal sellingPricePerTon;

    /** Momento da estabilização (timestamp do servidor). */
    @Column(name = "weighed_at", nullable = false, updatable = false)
    private Instant weighedAt;
}

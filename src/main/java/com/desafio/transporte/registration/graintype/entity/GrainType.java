package com.desafio.transporte.registration.graintype.entity;

import com.desafio.transporte.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Tipo de Grão (GrainType): nome e preço de compra por tonelada.
 * A quantidade disponível na doca é derivada das pesagens (fora desta entidade) — não há coluna aqui.
 */
@Entity
@Table(name = "grain_type")
@Getter
@Setter
public class GrainType extends BaseEntity {

    @Column(nullable = false, length = 120)
    private String name;

    /** Preço de compra por tonelada. Precision/scale devem casar com a coluna NUMERIC(15,2) da migration. */
    @Column(name = "purchase_price_per_ton", nullable = false, precision = 15, scale = 2)
    private BigDecimal purchasePricePerTon;
}

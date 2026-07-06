package com.desafio.transporte.registration.truck.entity;

import com.desafio.transporte.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Caminhão (Truck): identificado pela placa (armazenada normalizada, 7 caracteres).
 * {@code tare} é o peso do veículo vazio, em toneladas.
 */
@Entity
@Table(name = "truck")
@Getter
@Setter
public class Truck extends BaseEntity {

    @Column(nullable = false, length = 7)
    private String plate;

    /** Peso do veículo vazio, em toneladas. Precision/scale casam com NUMERIC(12,3) da migration. */
    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal tare;
}

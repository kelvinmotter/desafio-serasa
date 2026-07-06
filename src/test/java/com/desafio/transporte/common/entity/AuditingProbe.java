package com.desafio.transporte.common.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Entidade de teste (só existe em sources de teste) para exercitar o comportamento
 * de auditoria/soft delete de {@link BaseEntity} sem depender de nenhum agregado real.
 */
@Entity
@Table(name = "auditing_probe")
@Getter
@Setter
@NoArgsConstructor
public class AuditingProbe extends BaseEntity {

    private String label;

    public AuditingProbe(String label) {
        this.label = label;
    }
}

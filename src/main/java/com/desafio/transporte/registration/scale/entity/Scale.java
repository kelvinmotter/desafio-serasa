package com.desafio.transporte.registration.scale.entity;

import com.desafio.transporte.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * Balança (Scale): pertence a uma Filial ({@code branchId}) e é a origem das leituras do ESP32.
 * {@code externalId} é o hash de identificação externa (editável, único entre ativos).
 */
@Entity
@Table(name = "scale")
@Getter
@Setter
public class Scale extends BaseEntity {

    @Column(name = "external_id", nullable = false, length = 128)
    private String externalId;

    @Column(name = "branch_id", nullable = false)
    private Long branchId;

    /**
     * Credencial usada pela balança para autenticar na ingestão (header {@code X-Scale-Api-Key}).
     * Gerada pelo servidor no {@code create} (nunca escolhida pelo emissor) e imutável pelo
     * {@code update} comum — rotação fica fora de escopo desta feature.
     */
    @Column(name = "api_key", nullable = false, length = 64, updatable = false)
    private String apiKey;
}

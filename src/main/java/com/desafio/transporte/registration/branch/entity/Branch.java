package com.desafio.transporte.registration.branch.entity;

import com.desafio.transporte.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Filial (Branch): unidade da empresa. Balanças e transações pertencem a uma filial. */
@Entity
@Table(name = "branch")
@Getter
@Setter
public class Branch extends BaseEntity {

    @Column(nullable = false, length = 30)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 120)
    private String city;

    @Column(nullable = false, length = 2)
    private String state;

    @Column(nullable = false, length = 255)
    private String address;
}

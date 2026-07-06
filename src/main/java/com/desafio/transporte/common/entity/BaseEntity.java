package com.desafio.transporte.common.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PreUpdate;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;

/**
 * Superclasse comum a todos os agregados de cadastro.
 * Concentra a identidade, os campos de auditoria (preenchidos automaticamente
 * pelo JPA Auditing) e o marcador de soft delete ({@code deletedAt}).
 */
@Getter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Instante de criação — preenchido uma única vez, nunca atualizado. */
    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Instante da última modificação; {@code null} enquanto o registro nunca foi atualizado. */
    @Column(name = "updated_at")
    private Instant updatedAt;

    /** Marcador de soft delete; {@code null} enquanto o registro está ativo. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** Preenche {@code updatedAt} apenas em atualizações — nunca no insert inicial. */
    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    /** Indica se o registro foi logicamente removido. */
    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** Marca o registro como logicamente removido (soft delete). */
    public void markDeleted() {
        this.deletedAt = Instant.now();
    }
}

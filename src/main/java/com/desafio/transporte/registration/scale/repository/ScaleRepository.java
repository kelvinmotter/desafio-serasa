package com.desafio.transporte.registration.scale.repository;

import com.desafio.transporte.registration.scale.entity.Scale;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Acesso a dados de Balança. Todas as consultas de leitura ignoram registros
 * logicamente removidos ({@code deleted_at IS NOT NULL}).
 */
public interface ScaleRepository extends JpaRepository<Scale, Long> {

    Optional<Scale> findByIdAndDeletedAtIsNull(Long id);

    List<Scale> findAllByDeletedAtIsNull();

    /** Resolve a Balança ativa pelo hash externo enviado pelo ESP32 na ingestão. */
    Optional<Scale> findByExternalIdAndDeletedAtIsNull(String externalId);

    /** Suporta a checagem de unicidade do hash externo apenas entre registros ativos. */
    boolean existsByExternalIdAndDeletedAtIsNull(String externalId);

    /** Suporta o bloqueio de deleção de Filial que possua Balanças ativas associadas. */
    boolean existsByBranchIdAndDeletedAtIsNull(Long branchId);
}

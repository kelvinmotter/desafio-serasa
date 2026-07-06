package com.desafio.transporte.registration.graintype.repository;

import com.desafio.transporte.registration.graintype.entity.GrainType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Acesso a dados de Tipo de Grão. Todas as consultas de leitura ignoram registros
 * logicamente removidos ({@code deleted_at IS NOT NULL}).
 */
public interface GrainTypeRepository extends JpaRepository<GrainType, Long> {

    Optional<GrainType> findByIdAndDeletedAtIsNull(Long id);

    List<GrainType> findAllByDeletedAtIsNull();

    /** Suporta a checagem de unicidade de nome apenas entre registros ativos. */
    boolean existsByNameAndDeletedAtIsNull(String name);

    /** Suporta a validação de referência a um Tipo de Grão ativo (ex: ao abrir Transação). */
    boolean existsByIdAndDeletedAtIsNull(Long id);
}

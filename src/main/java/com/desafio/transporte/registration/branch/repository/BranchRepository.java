package com.desafio.transporte.registration.branch.repository;

import com.desafio.transporte.registration.branch.entity.Branch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Acesso a dados de Filial. Todas as consultas de leitura ignoram registros
 * logicamente removidos ({@code deleted_at IS NOT NULL}).
 */
public interface BranchRepository extends JpaRepository<Branch, Long> {

    Optional<Branch> findByIdAndDeletedAtIsNull(Long id);

    List<Branch> findAllByDeletedAtIsNull();

    /** Suporta a checagem de unicidade de código apenas entre registros ativos. */
    boolean existsByCodeAndDeletedAtIsNull(String code);

    /** Suporta a validação de referência a uma Filial ativa (ex: ao cadastrar Balança). */
    boolean existsByIdAndDeletedAtIsNull(Long id);
}

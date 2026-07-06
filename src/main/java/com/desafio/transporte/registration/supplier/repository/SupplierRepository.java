package com.desafio.transporte.registration.supplier.repository;

import com.desafio.transporte.registration.supplier.entity.Supplier;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Acesso a dados de Fornecedor. Todas as consultas de leitura ignoram registros
 * logicamente removidos ({@code deleted_at IS NOT NULL}).
 */
public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    Optional<Supplier> findByIdAndDeletedAtIsNull(Long id);

    List<Supplier> findAllByDeletedAtIsNull();

    /** Suporta a checagem de unicidade de código apenas entre registros ativos. */
    boolean existsByCodeAndDeletedAtIsNull(String code);

    /** Suporta a validação de referência a um Fornecedor ativo (ex: ao abrir Transação). */
    boolean existsByIdAndDeletedAtIsNull(Long id);
}

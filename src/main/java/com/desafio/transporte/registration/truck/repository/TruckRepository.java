package com.desafio.transporte.registration.truck.repository;

import com.desafio.transporte.registration.truck.entity.Truck;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Acesso a dados de Caminhão. Todas as consultas de leitura ignoram registros
 * logicamente removidos ({@code deleted_at IS NOT NULL}).
 */
public interface TruckRepository extends JpaRepository<Truck, Long> {

    Optional<Truck> findByIdAndDeletedAtIsNull(Long id);

    List<Truck> findAllByDeletedAtIsNull();

    /** Resolve o Caminhão ativo pela placa normalizada (usado na ingestão para obter a tara). */
    Optional<Truck> findByPlateAndDeletedAtIsNull(String plate);

    /** Suporta a checagem de unicidade de placa (já normalizada) apenas entre registros ativos. */
    boolean existsByPlateAndDeletedAtIsNull(String plate);

    /** Suporta a validação de referência a um Caminhão ativo (ex: ao abrir Transação). */
    boolean existsByIdAndDeletedAtIsNull(Long id);
}

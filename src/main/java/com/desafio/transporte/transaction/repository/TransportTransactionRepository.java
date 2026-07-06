package com.desafio.transporte.transaction.repository;

import com.desafio.transporte.transaction.entity.TransactionStatus;
import com.desafio.transporte.transaction.entity.TransportTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Acesso a dados de Transação de Transporte. Consultas de leitura ignoram registros
 * logicamente removidos ({@code deleted_at IS NOT NULL}). Os métodos {@code existsBy*Id*}
 * suportam o bloqueio de deleção dos cadastros referenciados (T6.6); o
 * {@code existsByTruckIdAndStatusAndDeletedAtIsNull} suporta o invariante "uma OPEN por caminhão".
 */
public interface TransportTransactionRepository extends JpaRepository<TransportTransaction, Long> {

    Optional<TransportTransaction> findByIdAndDeletedAtIsNull(Long id);

    List<TransportTransaction> findAllByDeletedAtIsNull();

    /**
     * Suporta o invariante "uma transação OPEN por caminhão": verifica se o caminhão já tem
     * uma transação ativa no status informado. A garantia definitiva (contra concorrência) é o
     * índice único parcial da V8; este método dá o 409 com mensagem clara no caminho normal.
     */
    boolean existsByTruckIdAndStatusAndDeletedAtIsNull(Long truckId, TransactionStatus status);

    /**
     * Resolve a transação ativa de um caminhão em um dado status. Usado na ingestão para achar a
     * ÚNICA transação OPEN do caminhão da leitura (unicidade garantida pela V8), sem ambiguidade.
     */
    Optional<TransportTransaction> findByTruckIdAndStatusAndDeletedAtIsNull(Long truckId, TransactionStatus status);

    boolean existsByTruckIdAndDeletedAtIsNull(Long truckId);

    boolean existsByGrainTypeIdAndDeletedAtIsNull(Long grainTypeId);

    boolean existsByBranchIdAndDeletedAtIsNull(Long branchId);

    boolean existsBySupplierIdAndDeletedAtIsNull(Long supplierId);
}

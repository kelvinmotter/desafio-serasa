package com.desafio.transporte.transaction.repository;

import com.desafio.transporte.transaction.entity.WeighingRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

/**
 * Acesso a dados de Registro de Pesagem. Além do CRUD, expõe a agregação de peso líquido por
 * tipo de grão que alimenta {@code availableQuantity} — considerando apenas pesagens ativas de
 * Transações {@code FINISHED} e não deletadas.
 */
public interface WeighingRecordRepository extends JpaRepository<WeighingRecord, Long> {

    /** Suporta a persistência única: evita gravar duas pesagens para a mesma transação. */
    boolean existsByTransportTransactionId(Long transportTransactionId);

    /**
     * Soma do peso líquido de um tipo de grão (estoque disponível na doca). Considera apenas
     * pesagens ativas de transações FINISHED e não deletadas. Retorna 0 quando não há pesagens.
     */
    @Query("""
            select coalesce(sum(w.netWeight), 0)
            from WeighingRecord w, TransportTransaction t
            where t.id = w.transportTransactionId
              and t.status = com.desafio.transporte.transaction.entity.TransactionStatus.FINISHED
              and t.deletedAt is null
              and w.deletedAt is null
              and w.grainTypeId = :grainTypeId
            """)
    BigDecimal sumNetWeightByGrainType(@Param("grainTypeId") Long grainTypeId);

    /**
     * Soma do peso líquido de um grão <b>naquela filial</b> (estoque da doca para fins de margem).
     * A filial vem de {@code TransportTransaction.branchId} (filial-destino), reutilizando o join já
     * existente com a transação e acrescentando o filtro de filial — não há {@code branch_id} em
     * {@code weighing_record}. Considera só pesagens ativas de transações FINISHED. 0 se não houver.
     */
    @Query("""
            select coalesce(sum(w.netWeight), 0)
            from WeighingRecord w, TransportTransaction t
            where t.id = w.transportTransactionId
              and t.status = com.desafio.transporte.transaction.entity.TransactionStatus.FINISHED
              and t.deletedAt is null
              and w.deletedAt is null
              and w.grainTypeId = :grainTypeId
              and t.branchId = :branchId
            """)
    BigDecimal sumNetWeightByGrainTypeAndBranch(@Param("grainTypeId") Long grainTypeId,
                                                @Param("branchId") Long branchId);

    /**
     * Agregação em lote do peso líquido por tipo de grão — usada no {@code findAll} de Tipo de Grão
     * para evitar N+1 (uma query em vez de uma por grão). Só inclui grãos que já têm pesagens.
     */
    @Query("""
            select w.grainTypeId as grainTypeId, coalesce(sum(w.netWeight), 0) as total
            from WeighingRecord w, TransportTransaction t
            where t.id = w.transportTransactionId
              and t.status = com.desafio.transporte.transaction.entity.TransactionStatus.FINISHED
              and t.deletedAt is null
              and w.deletedAt is null
            group by w.grainTypeId
            """)
    List<GrainAvailability> sumNetWeightGroupedByGrainType();

    /** Projeção da agregação em lote: peso líquido total disponível por tipo de grão. */
    interface GrainAvailability {
        Long getGrainTypeId();

        BigDecimal getTotal();
    }
}

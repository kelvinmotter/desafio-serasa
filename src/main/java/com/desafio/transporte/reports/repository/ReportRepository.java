package com.desafio.transporte.reports.repository;

import com.desafio.transporte.transaction.entity.WeighingRecord;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Acesso a dados dos relatórios administrativos: agregações de leitura pura sobre
 * {@code WeighingRecord}/{@code TransportTransaction} e o cadastro correspondente (Filial, Tipo de
 * Grão, Fornecedor), sempre restritas a transações {@code FINISHED} e registros não deletados — mesmo
 * filtro já usado nas agregações de estoque de {@code WeighingRecordRepository}. Sem CRUD (a feature
 * não é dona de nenhuma entidade própria): a interface estende apenas o marcador {@link Repository}.
 */
public interface ReportRepository extends Repository<WeighingRecord, Long> {

    /**
     * Volume de pesagens por filial num período opcional (ambos os limites inclusive). Sem período,
     * cobre todo o histórico. Filiais sem nenhuma pesagem no critério não aparecem.
     * {@code startDate}/{@code endDate} aceitam {@code null} individualmente — contrato válido de
     * "sem limite inferior/superior", não um valor a ser tratado como erro.
     * <p>
     * O {@code cast(:param as timestamp)} na checagem "is null" é necessário: sem ele, quando o
     * parâmetro chega {@code null}, o driver JDBC do Postgres não consegue inferir o tipo do
     * placeholder nesse ponto da query (SQLState 42P18 — "could not determine data type of
     * parameter"), já que "IS NULL" isoladamente não dá contexto de tipo suficiente.
     */
    @Query("""
            select b.id as branchId, b.name as branchName,
                   count(w.id) as weighingCount, coalesce(sum(w.netWeight), 0) as totalNetWeight
            from WeighingRecord w, TransportTransaction t, Branch b
            where t.id = w.transportTransactionId
              and b.id = t.branchId
              and t.status = com.desafio.transporte.transaction.entity.TransactionStatus.FINISHED
              and t.deletedAt is null
              and w.deletedAt is null
              and (cast(:startDate as timestamp) is null or w.weighedAt >= :startDate)
              and (cast(:endDate as timestamp) is null or w.weighedAt <= :endDate)
            group by b.id, b.name
            order by b.name
            """)
    List<WeighingVolumeByBranch> weighingVolumeByBranch(@Param("startDate") Instant startDate,
                                                         @Param("endDate") Instant endDate);

    /** Projeção do relatório de volume por filial. */
    interface WeighingVolumeByBranch {
        Long getBranchId();

        String getBranchName();

        Long getWeighingCount();

        BigDecimal getTotalNetWeight();
    }

    /**
     * Margem média aplicada e preço de venda médio por tonelada, por tipo de grão, usando o
     * <b>snapshot congelado</b> na estabilização ({@code appliedMarginPercent}/{@code
     * sellingPricePerTon}), não a cotação on-demand. Só considera pesagens com snapshot presente
     * (pós-{@code pricing}); grãos sem nenhuma pesagem com snapshot não aparecem.
     */
    @Query("""
            select g.id as grainTypeId, g.name as grainTypeName,
                   avg(w.appliedMarginPercent) as averageMarginPercent,
                   avg(w.sellingPricePerTon) as averageSellingPricePerTon,
                   count(w.id) as sampleCount
            from WeighingRecord w, TransportTransaction t, GrainType g
            where t.id = w.transportTransactionId
              and g.id = w.grainTypeId
              and t.status = com.desafio.transporte.transaction.entity.TransactionStatus.FINISHED
              and t.deletedAt is null
              and w.deletedAt is null
              and w.appliedMarginPercent is not null
            group by g.id, g.name
            order by g.name
            """)
    List<AverageMarginByGrain> averageMarginByGrain();

    /** Projeção do relatório de margem média por grão. */
    interface AverageMarginByGrain {
        Long getGrainTypeId();

        String getGrainTypeName();

        BigDecimal getAverageMarginPercent();

        BigDecimal getAverageSellingPricePerTon();

        Long getSampleCount();
    }

    /**
     * Volume total entregue por fornecedor (origem da transação) num período opcional, ordenado
     * decrescente pelo volume — a numeração da posição e o corte por {@code limit} ficam a cargo do
     * service. Fornecedores sem nenhuma entrega no critério não aparecem. Mesma semântica de
     * {@code null} individual em {@code startDate}/{@code endDate} do {@link #weighingVolumeByBranch}.
     */
    @Query("""
            select s.id as supplierId, s.name as supplierName,
                   coalesce(sum(w.netWeight), 0) as totalNetWeight, count(w.id) as weighingCount
            from WeighingRecord w, TransportTransaction t, Supplier s
            where t.id = w.transportTransactionId
              and s.id = t.supplierId
              and t.status = com.desafio.transporte.transaction.entity.TransactionStatus.FINISHED
              and t.deletedAt is null
              and w.deletedAt is null
              and (cast(:startDate as timestamp) is null or w.weighedAt >= :startDate)
              and (cast(:endDate as timestamp) is null or w.weighedAt <= :endDate)
            group by s.id, s.name
            order by sum(w.netWeight) desc
            """)
    List<SupplierVolume> supplierVolumeRanking(@Param("startDate") Instant startDate,
                                                @Param("endDate") Instant endDate);

    /** Projeção do ranking de fornecedores por volume (sem posição — atribuída pelo service). */
    interface SupplierVolume {
        Long getSupplierId();

        String getSupplierName();

        BigDecimal getTotalNetWeight();

        Long getWeighingCount();
    }
}

package com.desafio.transporte.reports.controller;

import com.desafio.transporte.reports.record.GrainMarginReportItem;
import com.desafio.transporte.reports.record.SupplierRankingItem;
import com.desafio.transporte.reports.record.WeighingVolumeReportItem;
import com.desafio.transporte.reports.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Endpoints de relatórios administrativos: leitura pura sobre dados já persistidos por
 * {@code cadastros}, {@code ingestion-stabilization} e {@code pricing}. Sem lógica de negócio
 * aqui; apenas delega ao {@link ReportService}.
 */
@RestController
@RequestMapping("/reports")
@Tag(name = "Relatórios", description = "Estatísticas administrativas agregadas sobre pesagens, margem e fornecedores.")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping("/weighing-volume")
    @Operation(
            summary = "Volume de pesagens por filial",
            description = "Quantidade de pesagens e peso líquido total por filial, num período opcional "
                    + "(ambos os limites inclusive). Sem período, cobre todo o histórico.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Relatório calculado."),
            @ApiResponse(responseCode = "400", description = "Parâmetro de data em formato inválido."),
            @ApiResponse(responseCode = "422", description = "startDate posterior a endDate.")
    })
    public List<WeighingVolumeReportItem> weighingVolumeByBranch(
            @RequestParam(required = false) Instant startDate,
            @RequestParam(required = false) Instant endDate) {
        return service.weighingVolumeByBranch(startDate, endDate);
    }

    @GetMapping("/average-margin-by-grain")
    @Operation(
            summary = "Margem média aplicada por tipo de grão",
            description = "Margem e preço de venda médios por tonelada, por grão, calculados sobre o "
                    + "snapshot de precificação congelado na estabilização (não a cotação on-demand). "
                    + "Grãos sem nenhuma pesagem com snapshot não aparecem.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Relatório calculado.")
    })
    public List<GrainMarginReportItem> averageMarginByGrain() {
        return service.averageMarginByGrain();
    }

    @GetMapping("/supplier-ranking")
    @Operation(
            summary = "Ranking de fornecedores por volume entregue",
            description = "Fornecedores ordenados por peso líquido total entregue (desc), num período "
                    + "opcional; `limit` corta o topo N quando informado.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Relatório calculado."),
            @ApiResponse(responseCode = "400", description = "Parâmetro de data em formato inválido."),
            @ApiResponse(responseCode = "422", description = "startDate posterior a endDate, ou limit <= 0.")
    })
    public List<SupplierRankingItem> supplierRanking(
            @RequestParam(required = false) Instant startDate,
            @RequestParam(required = false) Instant endDate,
            @RequestParam(required = false) Integer limit) {
        return service.supplierRanking(startDate, endDate, limit);
    }
}

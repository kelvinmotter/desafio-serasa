package com.desafio.transporte.pricing.controller;

import com.desafio.transporte.pricing.record.QuoteResponse;
import com.desafio.transporte.pricing.service.PricingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoint de cotação on-demand do preço de venda de um grão numa filial. Leitura pura: calcula a
 * margem por escassez a partir do estoque no momento da consulta e devolve o preço de venda — nada
 * é persistido. Sem lógica de negócio aqui; apenas delega ao service.
 */
@RestController
@RequestMapping("/pricing")
@Tag(name = "Precificação", description = "Cotação on-demand do preço de venda por escassez.")
public class PricingController {

    private final PricingService service;

    public PricingController(PricingService service) {
        this.service = service;
    }

    @GetMapping("/quote")
    @Operation(
            summary = "Cota o preço de venda de um grão numa filial",
            description = "Calcula a margem de lucro (5%–20%, inversamente proporcional ao estoque do grão "
                    + "naquela filial) e o preço de venda por tonelada, a partir do estoque no momento da "
                    + "consulta. Derivado on-demand — nada é congelado.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cotação calculada."),
            @ApiResponse(responseCode = "400", description = "Parâmetro obrigatório ausente ou inválido."),
            @ApiResponse(responseCode = "404", description = "Grão ou filial inexistente/inativo.")
    })
    public QuoteResponse quote(@RequestParam Long grainTypeId, @RequestParam Long branchId) {
        return service.quote(grainTypeId, branchId);
    }
}

package com.desafio.transporte.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Metadados da documentação OpenAPI. O springdoc gera a especificação a partir dos controllers
 * e a expõe em {@code /v3/api-docs}; a UI é acessível por {@code /swagger-ui.html}
 * (redireciona para {@code /swagger-ui/index.html}).
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI transporteOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("Sistema de Pesagem de Grãos — API de Cadastros")
                .description("""
                        Cadastros base do sistema de transporte de grãos: Caminhão, Tipo de Grão, Filial,
                        Fornecedor, Balança e Transação de Transporte. Erros seguem o corpo padrão ApiError
                        com os códigos 400 (validação), 404 (não encontrado), 409 (conflito de unicidade/estado)
                        e 422 (referência inexistente).""")
                .version("v1"));
    }
}

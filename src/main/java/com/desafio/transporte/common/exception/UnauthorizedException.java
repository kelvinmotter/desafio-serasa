package com.desafio.transporte.common.exception;

/**
 * Credencial ausente ou inválida — mapeada para HTTP 401. Mensagem sempre genérica: nunca
 * diferencia "recurso inexistente" de "credencial errada", para não permitir enumeração
 * (ex.: descobrir quais balanças existem por tentativa e erro).
 */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}

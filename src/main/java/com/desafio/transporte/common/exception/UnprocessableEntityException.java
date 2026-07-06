package com.desafio.transporte.common.exception;

/**
 * Entrada sintaticamente válida mas semanticamente inconsistente — mapeada para HTTP 422.
 * Ex.: referência a um id (branchId, truckId, etc.) que não existe ao criar um registro.
 */
public class UnprocessableEntityException extends RuntimeException {

    public UnprocessableEntityException(String message) {
        super(message);
    }

    public UnprocessableEntityException(String resource, Object id) {
        super("Referência inexistente para %s: %s".formatted(resource, id));
    }
}

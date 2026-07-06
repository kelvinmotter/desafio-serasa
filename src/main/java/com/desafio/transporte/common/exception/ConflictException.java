package com.desafio.transporte.common.exception;

/**
 * Conflito de estado ou de unicidade — mapeada para HTTP 409.
 * Ex.: placa/código duplicado, transição de estado inválida, delete com histórico associado.
 */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}

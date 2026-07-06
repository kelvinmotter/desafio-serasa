package com.desafio.transporte.common.exception;

/** Recurso inexistente em get/update/delete — mapeada para HTTP 404. */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }

    public ResourceNotFoundException(String resource, Object id) {
        super("%s não encontrado(a): %s".formatted(resource, id));
    }
}

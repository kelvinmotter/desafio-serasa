package com.desafio.transporte.common.error;

import java.time.Instant;
import java.util.List;

/**
 * Corpo de erro padrão da API, uniforme entre todos os recursos.
 * {@code fieldErrors} só é populado em falhas de validação (400).
 */
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        List<FieldError> fieldErrors
) {

    /** Erro associado a um campo específico da entrada. */
    public record FieldError(String field, String message) {
    }

    public static ApiError of(int status, String error, String message, String path) {
        return new ApiError(Instant.now(), status, error, message, path, List.of());
    }

    public static ApiError of(int status, String error, String message, String path, List<FieldError> fieldErrors) {
        return new ApiError(Instant.now(), status, error, message, path, fieldErrors);
    }
}

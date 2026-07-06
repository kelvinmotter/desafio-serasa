package com.desafio.transporte.common.error;

import com.desafio.transporte.common.exception.ConflictException;
import com.desafio.transporte.common.exception.ResourceNotFoundException;
import com.desafio.transporte.common.exception.UnauthorizedException;
import com.desafio.transporte.common.exception.UnprocessableEntityException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller exclusivo de teste para exercitar o {@link GlobalExceptionHandler}
 * de forma isolada, sem depender de nenhum recurso real da aplicação.
 */
@RestController
@RequestMapping("/__probe")
class ErrorProbeController {

    record ProbeBody(@NotBlank String name) {
    }

    @PostMapping("/validate")
    void validate(@Valid @RequestBody ProbeBody body) {
    }

    @GetMapping("/not-found")
    void notFound() {
        throw new ResourceNotFoundException("Branch", 1L);
    }

    @GetMapping("/conflict")
    void conflict() {
        throw new ConflictException("Código já cadastrado");
    }

    @GetMapping("/unprocessable")
    void unprocessable() {
        throw new UnprocessableEntityException("Branch", 99L);
    }

    @GetMapping("/data-integrity")
    void dataIntegrity() {
        throw new DataIntegrityViolationException("duplicate key value violates unique constraint \"uk_branch_code\"");
    }

    @GetMapping("/unauthorized")
    void unauthorized() {
        throw new UnauthorizedException("Credencial de balança ausente ou inválida");
    }
}

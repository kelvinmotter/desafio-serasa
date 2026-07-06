package com.desafio.transporte.transaction.controller;

import com.desafio.transporte.transaction.record.TransportTransactionRequest;
import com.desafio.transporte.transaction.record.TransportTransactionResponse;
import com.desafio.transporte.transaction.service.TransportTransactionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * Endpoints REST da Transação de Transporte. Abertura via POST; transições via
 * {@code /finish} e {@code /cancel}; deleção lógica. Sem lógica de negócio — delega ao service.
 */
@RestController
@RequestMapping("/transactions")
public class TransportTransactionController {

    private final TransportTransactionService service;

    public TransportTransactionController(TransportTransactionService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<TransportTransactionResponse> open(@Valid @RequestBody TransportTransactionRequest request,
                                                             UriComponentsBuilder uriBuilder) {
        TransportTransactionResponse created = service.open(request);
        URI location = uriBuilder.path("/transactions/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{id}")
    public TransportTransactionResponse findById(@PathVariable Long id) {
        return service.findById(id);
    }

    @GetMapping
    public List<TransportTransactionResponse> findAll() {
        return service.findAll();
    }

    @PostMapping("/{id}/finish")
    public TransportTransactionResponse finish(@PathVariable Long id) {
        return service.finish(id);
    }

    @PostMapping("/{id}/cancel")
    public TransportTransactionResponse cancel(@PathVariable Long id) {
        return service.cancel(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}

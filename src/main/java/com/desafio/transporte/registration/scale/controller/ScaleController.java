package com.desafio.transporte.registration.scale.controller;

import com.desafio.transporte.registration.scale.record.ScaleCreatedResponse;
import com.desafio.transporte.registration.scale.record.ScaleRequest;
import com.desafio.transporte.registration.scale.record.ScaleResponse;
import com.desafio.transporte.registration.scale.service.ScaleService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.List;

/** Endpoints REST do cadastro de Balança. Sem lógica de negócio — apenas delega ao service. */
@RestController
@RequestMapping("/scales")
public class ScaleController {

    private final ScaleService service;

    public ScaleController(ScaleService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ScaleCreatedResponse> create(@Valid @RequestBody ScaleRequest request,
                                                UriComponentsBuilder uriBuilder) {
        ScaleCreatedResponse created = service.create(request);
        URI location = uriBuilder.path("/scales/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{id}")
    public ScaleResponse findById(@PathVariable Long id) {
        return service.findById(id);
    }

    @GetMapping
    public List<ScaleResponse> findAll() {
        return service.findAll();
    }

    @PutMapping("/{id}")
    public ScaleResponse update(@PathVariable Long id, @Valid @RequestBody ScaleRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}

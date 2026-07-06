package com.desafio.transporte.registration.truck.controller;

import com.desafio.transporte.registration.truck.record.TruckRequest;
import com.desafio.transporte.registration.truck.record.TruckResponse;
import com.desafio.transporte.registration.truck.service.TruckService;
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

/** Endpoints REST do cadastro de Caminhão. Sem lógica de negócio — apenas delega ao service. */
@RestController
@RequestMapping("/trucks")
public class TruckController {

    private final TruckService service;

    public TruckController(TruckService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<TruckResponse> create(@Valid @RequestBody TruckRequest request,
                                                UriComponentsBuilder uriBuilder) {
        TruckResponse created = service.create(request);
        URI location = uriBuilder.path("/trucks/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{id}")
    public TruckResponse findById(@PathVariable Long id) {
        return service.findById(id);
    }

    @GetMapping
    public List<TruckResponse> findAll() {
        return service.findAll();
    }

    @PutMapping("/{id}")
    public TruckResponse update(@PathVariable Long id, @Valid @RequestBody TruckRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}

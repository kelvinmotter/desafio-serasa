package com.desafio.transporte.registration.graintype.controller;

import com.desafio.transporte.registration.graintype.record.GrainTypeRequest;
import com.desafio.transporte.registration.graintype.record.GrainTypeResponse;
import com.desafio.transporte.registration.graintype.service.GrainTypeService;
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

/** Endpoints REST do cadastro de Tipo de Grão. Sem lógica de negócio — apenas delega ao service. */
@RestController
@RequestMapping("/grain-types")
public class GrainTypeController {

    private final GrainTypeService service;

    public GrainTypeController(GrainTypeService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<GrainTypeResponse> create(@Valid @RequestBody GrainTypeRequest request,
                                                    UriComponentsBuilder uriBuilder) {
        GrainTypeResponse created = service.create(request);
        URI location = uriBuilder.path("/grain-types/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/{id}")
    public GrainTypeResponse findById(@PathVariable Long id) {
        return service.findById(id);
    }

    @GetMapping
    public List<GrainTypeResponse> findAll() {
        return service.findAll();
    }

    @PutMapping("/{id}")
    public GrainTypeResponse update(@PathVariable Long id, @Valid @RequestBody GrainTypeRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}

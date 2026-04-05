package com.vx.notificationlistener.controller;

import com.vx.notificationlistener.dto.DispositivoVincularDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/pagos/dispositivos")
public class DispositivoController {

    private static final Logger log = LoggerFactory.getLogger(DispositivoController.class);

    @PostMapping("/vincular")
    public Mono<ResponseEntity<Map<String, String>>> vincular(
            @RequestBody DispositivoVincularDTO dto
    ) {
        log.info("\n" +
            "========================================================\n" +
            "  DISPOSITIVO VINCULADO\n" +
            "========================================================\n" +
            "  Codigo:     {}\n" +
            "  Dispositivo:{}\n" +
            "  Modelo:     {}\n" +
            "  OS:         {}\n" +
            "========================================================",
            dto.codigoVinculacion(),
            dto.dispositivoId(),
            dto.modelo(),
            dto.osVersion()
        );

        var response = Map.of(
                "status", "ok",
                "tenantId", "tenant-demo-001",
                "token", UUID.randomUUID().toString(),
                "dispositivoId", dto.dispositivoId()
        );

        return Mono.just(ResponseEntity.ok(response));
    }
}

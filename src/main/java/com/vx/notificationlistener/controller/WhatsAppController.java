package com.vx.notificationlistener.controller;

import com.vx.notificationlistener.service.WhatsAppService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1/whatsapp")
public class WhatsAppController {

    private final WhatsAppService whatsAppService;

    public WhatsAppController(WhatsAppService whatsAppService) {
        this.whatsAppService = whatsAppService;
    }

    /**
     * Verifica si el BuilderBot está activo.
     * GET /api/v1/whatsapp/status
     */
    @GetMapping("/status")
    public Mono<ResponseEntity<String>> getStatus() {
        return whatsAppService.getBotStatus()
                .map(ResponseEntity::ok)
                .onErrorResume(e -> Mono.just(
                        ResponseEntity.internalServerError()
                                .body("{\"error\":\"BuilderBot no disponible: " + e.getMessage() + "\"}")
                ));
    }

    /**
     * Lista los grupos de WhatsApp para obtener el JID del grupo.
     * GET /api/v1/whatsapp/groups
     */
    @GetMapping("/groups")
    public Mono<ResponseEntity<String>> getGroups() {
        return whatsAppService.getGroups()
                .map(ResponseEntity::ok)
                .onErrorResume(e -> Mono.just(
                        ResponseEntity.internalServerError()
                                .body("{\"error\":\"" + e.getMessage() + "\"}")
                ));
    }
}

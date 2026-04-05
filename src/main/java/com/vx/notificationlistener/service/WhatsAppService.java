package com.vx.notificationlistener.service;

import com.vx.notificationlistener.config.WhatsAppConfig;
import com.vx.notificationlistener.dto.PagoIngestDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.Map;

@Service
public class WhatsAppService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppService.class);

    private final WebClient webClient;
    private final WhatsAppConfig config;

    public WhatsAppService(WebClient botWebClient, WhatsAppConfig config) {
        this.webClient = botWebClient;
        this.config = config;
    }

    /**
     * Envía un pago al grupo de WhatsApp vía BuilderBot (/v1/pago).
     * El bot se encarga del formateo del mensaje.
     */
    public Mono<Void> sendPagoToGroup(PagoIngestDTO pago) {
        String groupId = config.getGroupId();
        if (groupId == null || groupId.isBlank()) {
            log.warn("⚠ WhatsApp: group-id no configurado — agrega whatsapp.group-id en application.properties");
            return Mono.empty();
        }
        if ("debug".equalsIgnoreCase(pago.tipo())) {
            return Mono.empty();
        }

        Map<String, Object> body = new HashMap<>();
        body.put("number",          groupId);
        body.put("tipo",            pago.tipo());
        body.put("monto",           pago.monto());
        body.put("pagador",         pago.pagador());
        body.put("numeroOperacion", pago.numeroOperacion());
        body.put("fechaHora",       pago.fechaHora());
        body.put("bancoOrigen",     pago.bancoOrigen());

        return webClient.post()
                .uri("/v1/pago")
                .bodyValue(body)
                .retrieve()
                .bodyToMono(String.class)
                .doOnSuccess(r -> log.info("✅ WhatsApp: pago enviado al grupo — {} S/{}", pago.pagador(), pago.monto()))
                .doOnError(e -> log.error("❌ WhatsApp: error enviando pago — {}", e.getMessage()))
                .onErrorResume(e -> Mono.empty())
                .then();
    }

    /**
     * Verifica si el BuilderBot está activo (GET /).
     */
    public Mono<String> getBotStatus() {
        return webClient.get()
                .uri("/")
                .retrieve()
                .bodyToMono(String.class)
                .doOnSuccess(r -> log.info("✅ BuilderBot activo"))
                .doOnError(e -> log.error("❌ BuilderBot no responde: {}", e.getMessage()));
    }

    /**
     * Obtiene los grupos de WhatsApp vía BuilderBot (GET /v1/grupos).
     * Úsalo para encontrar el JID del grupo y configurar whatsapp.group-id
     */
    public Mono<String> getGroups() {
        return webClient.get()
                .uri("/v1/grupos")
                .retrieve()
                .bodyToMono(String.class)
                .doOnError(e -> log.error("❌ Error obteniendo grupos: {}", e.getMessage()));
    }
}

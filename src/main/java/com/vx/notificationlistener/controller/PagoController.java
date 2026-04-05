package com.vx.notificationlistener.controller;

import com.vx.notificationlistener.dto.PagoIngestDTO;
import com.vx.notificationlistener.service.WhatsAppService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/pagos")
public class PagoController {

    private static final Logger log = LoggerFactory.getLogger(PagoController.class);
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final WhatsAppService whatsAppService;
    private int totalRecibidos = 0;

    public PagoController(WhatsAppService whatsAppService) {
        this.whatsAppService = whatsAppService;
    }

    @PostMapping("/ingest")
    public Mono<ResponseEntity<Map<String, Object>>> ingestPago(
            @RequestBody PagoIngestDTO pago,
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId
    ) {
        totalRecibidos++;
        String ts = pago.fechaHora() != null
                ? FMT.format(Instant.ofEpochMilli(pago.fechaHora()))
                : FMT.format(Instant.now());

        String tipoLabel = pago.tipo() != null ? pago.tipo().toUpperCase() : "N/A";
        String montoStr = pago.monto() != null ? String.format("%.2f", pago.monto()) : "0.00";
        String rawFormatted = pago.raw() != null ? pago.raw() : "(sin raw)";

        log.info("\n" +
            "========================================================\n" +
            "  PAGO RECIBIDO #{}\n" +
            "========================================================\n" +
            "  Tipo:             {}\n" +
            "  Monto:            S/ {}\n" +
            "  Pagador:          {}\n" +
            "  Nro Operacion:    {}\n" +
            "  Banco Origen:     {}\n" +
            "  Tel. Pagador:     {}\n" +
            "  Estado:           {}\n" +
            "  Fecha/Hora:       {}\n" +
            "--------------------------------------------------------\n" +
            "  Dispositivo ID:   {}\n" +
            "  Tenant ID:        {}\n" +
            "  Pago ID:          {}\n" +
            "--------------------------------------------------------\n" +
            "  RAW:\n{}\n" +
            "========================================================",
            totalRecibidos,
            tipoLabel,
            montoStr,
            pago.pagador(),
            pago.numeroOperacion(),
            pago.bancoOrigen(),
            pago.telefonoPagador(),
            pago.estado(),
            ts,
            deviceId != null ? deviceId : pago.dispositivoId(),
            tenantId,
            pago.id(),
            rawFormatted
        );

        var response = Map.of(
                "status", (Object) "ok",
                "message", "Pago recibido correctamente",
                "pagoId", pago.id() != null ? pago.id() : "unknown",
                "totalRecibidos", totalRecibidos
        );

        // Enviar notificación al grupo de WhatsApp (no bloquea la respuesta)
        whatsAppService.sendPagoToGroup(pago).subscribe();

        return Mono.just(ResponseEntity.ok(response));
    }
}

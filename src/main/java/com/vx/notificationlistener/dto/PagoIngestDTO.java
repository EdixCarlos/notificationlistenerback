package com.vx.notificationlistener.dto;
public record PagoIngestDTO(
        String id,
        String tipo,
        Double monto,
        String pagador,
        String numeroOperacion,
        String telefonoPagador,
        String bancoOrigen,
        Long fechaHora,
        String estado,
        String dispositivoId,
        String raw,
        Boolean enviado
) {}

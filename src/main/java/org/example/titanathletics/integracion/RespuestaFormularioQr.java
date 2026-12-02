package org.example.titanathletics.integracion;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Representa una respuesta individual leída desde Google Forms API ({@code forms.responses.list}).
 * Los valores provenientes de campos prerrellenados se reciben como texto sin confiar en ellos
 * y se validan nuevamente en la capa de negocio contra PostgreSQL.
 */
public record RespuestaFormularioQr(
        String responseId,
        String correoVerificado,
        String claseIdTexto,
        String claseDetalleTexto,
        Instant instanteEnvio
) {
    public LocalDateTime getFechaEnvioLocal() {
        return instanteEnvio != null
                ? LocalDateTime.ofInstant(instanteEnvio, ZoneId.systemDefault())
                : null;
    }
}

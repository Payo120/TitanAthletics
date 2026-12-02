package org.example.titanathletics.integracion;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Representa una respuesta individual leída desde Google Forms API ({@code forms.responses.list}).
 * Incluye tanto los datos de la clase solicitada como los datos opcionales de registro
 * para alta automática de nuevos miembros cuando el correo verificado aún no existe en PostgreSQL.
 */
public record RespuestaFormularioQr(
        String responseId,
        String correoVerificado,
        String claseIdTexto,
        String claseDetalleTexto,
        String claseOpcionTexto,
        String nombreCompleto,
        String documento,
        String telefono,
        String planMembresia,
        Instant instanteEnvio
) {
    public RespuestaFormularioQr(
            String responseId,
            String correoVerificado,
            String claseIdTexto,
            String claseDetalleTexto,
            Instant instanteEnvio
    ) {
        this(responseId, correoVerificado, claseIdTexto, claseDetalleTexto,
                null, null, null, null, null, instanteEnvio);
    }

    public LocalDateTime getFechaEnvioLocal() {
        return instanteEnvio != null
                ? LocalDateTime.ofInstant(instanteEnvio, ZoneId.systemDefault())
                : null;
    }
}

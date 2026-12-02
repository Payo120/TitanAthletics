package org.example.titanathletics.model;

/**
 * Resultado definitivo del procesamiento de una solicitud recibida desde Google Forms (QR).
 * Los fallos temporales (por ejemplo, sin conexión con Google) no se persisten aquí para permitir reintentos.
 */
public enum ResultadoSolicitudQr {
    CONFIRMADA,
    RECHAZADA
}

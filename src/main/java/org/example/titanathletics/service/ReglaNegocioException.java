package org.example.titanathletics.service;

/**
 * Excepción controlada para comunicar incumplimientos de reglas de negocio a las pantallas.
 */
public class ReglaNegocioException extends RuntimeException {

    public ReglaNegocioException(String mensaje) {
        super(mensaje);
    }

    public ReglaNegocioException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}

package org.example.titanathletics.model;

/**
 * Estado de asistencia de una reserva confirmada.
 * PENDIENTE se mantiene distinto de AUSENTE para reflejar que aún no se pasa lista.
 */
public enum EstadoAsistencia {
    PENDIENTE("Pendiente"),
    PRESENTE("Presente"),
    AUSENTE("Ausente");

    private final String etiqueta;

    EstadoAsistencia(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String getEtiqueta() {
        return etiqueta;
    }

    @Override
    public String toString() {
        return etiqueta;
    }
}

package org.example.titanathletics.model;

/**
 * Estado del ciclo de vida de una reserva. Se almacena como texto en PostgreSQL.
 */
public enum EstadoReserva {
    CONFIRMADA("Confirmada"),
    CANCELADA("Cancelada");

    private final String etiqueta;

    EstadoReserva(String etiqueta) {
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

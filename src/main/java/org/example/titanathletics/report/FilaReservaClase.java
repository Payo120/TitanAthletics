package org.example.titanathletics.report;

/**
 * Fila JavaBean para la TableView y la plantilla reservas_por_clase.jrxml.
 */
public class FilaReservaClase {

    private String miembro;
    private String documento;
    private String plan;
    private String fechaRegistro;
    private String asistencia;

    public FilaReservaClase(String miembro, String documento, String plan, String fechaRegistro, String asistencia) {
        this.miembro = miembro;
        this.documento = documento;
        this.plan = plan;
        this.fechaRegistro = fechaRegistro;
        this.asistencia = asistencia;
    }

    public String getMiembro() {
        return miembro;
    }

    public String getDocumento() {
        return documento;
    }

    public String getPlan() {
        return plan;
    }

    public String getFechaRegistro() {
        return fechaRegistro;
    }

    public String getAsistencia() {
        return asistencia;
    }
}

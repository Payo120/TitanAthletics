package org.example.titanathletics.report;

/**
 * Fila JavaBean para la TableView y la plantilla membresias.jrxml.
 */
public class FilaMembresia {

    private String miembro;
    private String documento;
    private String plan;
    private String fechaInicio;
    private String fechaFin;
    private String estado;

    public FilaMembresia(String miembro, String documento, String plan, String fechaInicio, String fechaFin, String estado) {
        this.miembro = miembro;
        this.documento = documento;
        this.plan = plan;
        this.fechaInicio = fechaInicio;
        this.fechaFin = fechaFin;
        this.estado = estado;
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

    public String getFechaInicio() {
        return fechaInicio;
    }

    public String getFechaFin() {
        return fechaFin;
    }

    public String getEstado() {
        return estado;
    }
}

package org.example.titanathletics.report;

/**
 * Fila JavaBean para la TableView y la plantilla resumen_actividad.jrxml.
 */
public class FilaResumenActividad {

    private String indicador;
    private String criterio;
    private Long total;

    public FilaResumenActividad(String indicador, String criterio, Long total) {
        this.indicador = indicador;
        this.criterio = criterio;
        this.total = total;
    }

    public String getIndicador() {
        return indicador;
    }

    public String getCriterio() {
        return criterio;
    }

    public Long getTotal() {
        return total;
    }
}

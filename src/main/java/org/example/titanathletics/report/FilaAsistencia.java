package org.example.titanathletics.report;

/**
 * Fila JavaBean para la TableView y la plantilla control_asistencia.jrxml.
 */
public class FilaAsistencia {

    private String fecha;
    private String hora;
    private String clase;
    private String miembro;
    private String documento;
    private String asistencia;

    public FilaAsistencia(String fecha, String hora, String clase, String miembro, String documento, String asistencia) {
        this.fecha = fecha;
        this.hora = hora;
        this.clase = clase;
        this.miembro = miembro;
        this.documento = documento;
        this.asistencia = asistencia;
    }

    public String getFecha() {
        return fecha;
    }

    public String getHora() {
        return hora;
    }

    public String getClase() {
        return clase;
    }

    public String getMiembro() {
        return miembro;
    }

    public String getDocumento() {
        return documento;
    }

    public String getAsistencia() {
        return asistencia;
    }
}

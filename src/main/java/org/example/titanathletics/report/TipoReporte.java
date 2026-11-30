package org.example.titanathletics.report;

/**
 * Catálogo de los cuatro reportes oficiales de Titan Athletics y sus plantillas JRXML.
 */
public enum TipoReporte {

    MEMBRESIAS(
            "Membresías activas y vencidas",
            "/reports/membresias.jrxml",
            "reporte_membresias.pdf"
    ),
    RESERVAS_POR_CLASE(
            "Reservas por clase",
            "/reports/reservas_por_clase.jrxml",
            "reporte_reservas_por_clase.pdf"
    ),
    CONTROL_ASISTENCIA(
            "Control de asistencia",
            "/reports/control_asistencia.jrxml",
            "reporte_control_asistencia.pdf"
    ),
    RESUMEN_ACTIVIDAD(
            "Resumen de actividad",
            "/reports/resumen_actividad.jrxml",
            "reporte_resumen_actividad.pdf"
    );

    private final String titulo;
    private final String rutaPlantilla;
    private final String nombreArchivoSugerido;

    TipoReporte(String titulo, String rutaPlantilla, String nombreArchivoSugerido) {
        this.titulo = titulo;
        this.rutaPlantilla = rutaPlantilla;
        this.nombreArchivoSugerido = nombreArchivoSugerido;
    }

    public String getTitulo() {
        return titulo;
    }

    public String getRutaPlantilla() {
        return rutaPlantilla;
    }

    public String getNombreArchivoSugerido() {
        return nombreArchivoSugerido;
    }

    @Override
    public String toString() {
        return titulo;
    }
}

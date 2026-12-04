package org.example.titanathletics.report;

import net.sf.jasperreports.engine.JasperPrint;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.example.titanathletics.controller.DialogoVistaPreviaReporte;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifica que las cuatro plantillas JRXML 7.0.8 compilen correctamente y generen PDFs válidos
 * tanto con datos (incluyendo tildes y eñes) como sin resultados.
 */
class PlantillasReporteTest {

    private static final Path DIR_SALIDA = Path.of("target", "reportes-prueba");
    private final ReporteService reporteService = new ReporteService();

    @BeforeAll
    static void prepararCarpeta() throws Exception {
        Files.createDirectories(DIR_SALIDA);
    }

    @Test
    void compilarYExportarMembresiasConDatosYSinDatos() throws Exception {
        List<FilaMembresia> filas = List.of(
                new FilaMembresia("Sofía Peña Morales", "001-120398-0001A", "Plan Mensual", "01/11/2026", "30/11/2026", "Activo"),
                new FilaMembresia("Andrés Núñez Castillo", "001-250897-0002B", "Plan Semanal", "01/10/2026", "07/10/2026", "Vencido")
        );
        Map<String, Object> params = new HashMap<>();
        params.put("titulo", "Reporte de Membresías Activas y Vencidas");
        params.put("filtrosAplicados", "Plan: Todos | Fecha de corte: 25/11/2026 | Estado: Todas");
        params.put("fechaGeneracion", "25/11/2026 10:30");
        params.put("totalRegistros", 2);
        params.put("totalActivos", 1);
        params.put("totalVencidos", 1);
        params.put("sinResultados", false);

        File pdfConDatos = DIR_SALIDA.resolve("membresias_datos.pdf").toFile();
        reporteService.exportarAPdf(new ResultadoReporte(TipoReporte.MEMBRESIAS, filas, params, ""), pdfConDatos);
        String texto = extraerTextoPdf(pdfConDatos);
        assertTrue(texto.contains("Sofía Peña Morales"), "Debe conservar tildes y eñe");
        assertTrue(texto.contains("Andrés Núñez Castillo"), "Debe conservar tilde y eñe");
        assertTrue(texto.contains("Activos: 1"));
        assertTrue(texto.contains("Vencidos: 1"));

        Map<String, Object> paramsVacio = new HashMap<>(params);
        paramsVacio.put("totalRegistros", 0);
        paramsVacio.put("totalActivos", 0);
        paramsVacio.put("totalVencidos", 0);
        paramsVacio.put("sinResultados", true);

        File pdfVacio = DIR_SALIDA.resolve("membresias_vacio.pdf").toFile();
        reporteService.exportarAPdf(new ResultadoReporte(TipoReporte.MEMBRESIAS, List.of(), paramsVacio, ""), pdfVacio);
        String textoVacio = extraerTextoPdf(pdfVacio);
        assertTrue(textoVacio.contains("No se encontraron membresías"));
    }

    @Test
    void compilarYExportarReservasPorClaseConDatosYSinInscritos() throws Exception {
        List<FilaReservaClase> filas = List.of(
                new FilaReservaClase("Sofía Peña Morales", "001-120398-0001A", "Plan Mensual", "24/11/2026 09:15", "Pendiente")
        );
        Map<String, Object> params = new HashMap<>();
        params.put("titulo", "Reporte de Reservas Confirmadas por Clase");
        params.put("filtrosAplicados", "Clase: Spinning de Alta Intensidad");
        params.put("fechaGeneracion", "25/11/2026 10:30");
        params.put("actividad", "Spinning de Alta Intensidad");
        params.put("instructor", "Laura Espinoza");
        params.put("fechaClase", "27/11/2026");
        params.put("horaClase", "18:00");
        params.put("cupoMaximo", 10);
        params.put("totalReservado", 1);
        params.put("cuposDisponibles", 9);
        params.put("sinResultados", false);

        File pdfConDatos = DIR_SALIDA.resolve("reservas_por_clase_datos.pdf").toFile();
        reporteService.exportarAPdf(new ResultadoReporte(TipoReporte.RESERVAS_POR_CLASE, filas, params, ""), pdfConDatos);
        String texto = extraerTextoPdf(pdfConDatos);
        assertTrue(texto.contains("Sofía Peña Morales"));
        assertTrue(texto.contains("Cupo máximo: 10"));
        assertTrue(texto.contains("Cupos disponibles: 9"));

        // Sin inscritos: los totales deben aparecer igual junto al mensaje claro de sin resultados.
        Map<String, Object> paramsVacio = new HashMap<>(params);
        paramsVacio.put("totalReservado", 0);
        paramsVacio.put("cuposDisponibles", 10);
        paramsVacio.put("sinResultados", true);

        File pdfVacio = DIR_SALIDA.resolve("reservas_por_clase_vacio.pdf").toFile();
        reporteService.exportarAPdf(new ResultadoReporte(TipoReporte.RESERVAS_POR_CLASE, List.of(), paramsVacio, ""), pdfVacio);
        String textoVacio = extraerTextoPdf(pdfVacio);
        assertTrue(textoVacio.contains("todavía no tiene personas con reserva confirmada"));
        assertTrue(textoVacio.contains("Cupo máximo: 10"));
        assertTrue(textoVacio.contains("Total reservado: 0"));
        assertTrue(textoVacio.contains("Cupos disponibles: 10"));
    }

    @Test
    void compilarYExportarControlAsistencia() throws Exception {
        List<FilaAsistencia> filas = List.of(
                new FilaAsistencia("23/11/2026", "08:00", "Entrenamiento Funcional", "Sofía Peña Morales", "001-120398-0001A", "Presente"),
                new FilaAsistencia("23/11/2026", "08:00", "Entrenamiento Funcional", "Andrés Núñez Castillo", "001-250897-0002B", "Ausente"),
                new FilaAsistencia("23/11/2026", "08:00", "Entrenamiento Funcional", "Valeria Gutiérrez Ríos", "001-040601-0003C", "Pendiente")
        );
        Map<String, Object> params = new HashMap<>();
        params.put("titulo", "Reporte de Control de Asistencia");
        params.put("filtrosAplicados", "Período: 01/11/2026 al 30/11/2026 | Clase: Todas");
        params.put("fechaGeneracion", "25/11/2026 10:30");
        params.put("totalRegistros", 3);
        params.put("totalPresentes", 1);
        params.put("totalAusentes", 1);
        params.put("totalPendientes", 1);
        params.put("sinResultados", false);

        File pdf = DIR_SALIDA.resolve("control_asistencia_datos.pdf").toFile();
        reporteService.exportarAPdf(new ResultadoReporte(TipoReporte.CONTROL_ASISTENCIA, filas, params, ""), pdf);
        String texto = extraerTextoPdf(pdf);
        assertTrue(texto.contains("Presentes: 1"));
        assertTrue(texto.contains("Ausentes: 1"));
        assertTrue(texto.contains("Pendientes: 1"));
        assertTrue(texto.contains("Valeria Gutiérrez Ríos"));
    }

    @Test
    void compilarYExportarResumenActividad() throws Exception {
        List<FilaResumenActividad> filas = List.of(
                new FilaResumenActividad("Miembros activos al cierre del período", "Membresía vigente al cierre.", 3L),
                new FilaResumenActividad("Clases programadas en el período", "Clases dentro del rango inclusivo.", 5L),
                new FilaResumenActividad("Reservas registradas en el período", "Incluye confirmadas y canceladas.", 9L)
        );
        Map<String, Object> params = new HashMap<>();
        params.put("titulo", "Resumen de Actividad del Período");
        params.put("filtrosAplicados", "Período inclusivo: 01/11/2026 al 30/11/2026");
        params.put("fechaGeneracion", "25/11/2026 10:30");
        params.put("miembrosActivosCierre", 3L);
        params.put("clasesProgramadas", 5L);
        params.put("reservasRegistradas", 9L);
        params.put("sinResultados", false);

        File pdf = DIR_SALIDA.resolve("resumen_actividad_datos.pdf").toFile();
        reporteService.exportarAPdf(new ResultadoReporte(TipoReporte.RESUMEN_ACTIVIDAD, filas, params, ""), pdf);
        String texto = extraerTextoPdf(pdf);
        assertTrue(texto.contains("Resumen de Actividad del Período"));
        assertTrue(texto.contains("Miembros activos al cierre del período"));
        assertTrue(texto.contains("Reservas registradas en el período"));
    }

    @Test
    void vistaPreviaYExportacionPdfCoincidenEnPaginacionYContenido() throws Exception {
        List<FilaMembresia> muchasFilas = new ArrayList<>();
        for (int i = 1; i <= 45; i++) {
            muchasFilas.add(new FilaMembresia(
                    "Miembro Prueba " + i,
                    String.format("001-010199-%04dA", i),
                    i % 2 == 0 ? "Plan Mensual" : "Plan Trimestral",
                    "01/11/2026",
                    "30/11/2026",
                    i % 3 == 0 ? "Vencido" : "Activo"
            ));
        }

        int vencidos = (int) muchasFilas.stream().filter(f -> "Vencido".equals(f.getEstado())).count();
        int activos = muchasFilas.size() - vencidos;

        Map<String, Object> params = new HashMap<>();
        params.put("titulo", "Reporte de Membresías Activas y Vencidas");
        params.put("filtrosAplicados", "Plan: Todos | Fecha de corte: 25/11/2026 | Estado: Todas");
        params.put("fechaGeneracion", "25/11/2026 10:30");
        params.put("totalRegistros", muchasFilas.size());
        params.put("totalActivos", activos);
        params.put("totalVencidos", vencidos);
        params.put("sinResultados", false);

        ResultadoReporte resultado = new ResultadoReporte(TipoReporte.MEMBRESIAS, muchasFilas, params, "");

        // 1. Generar JasperPrint para la vista previa y renderizar primera y última página
        JasperPrint print = reporteService.construirJasperPrint(resultado);
        assertNotNull(print);
        int paginasPreview = print.getPages().size();
        assertTrue(paginasPreview >= 2, "45 filas deben generar al menos 2 páginas para probar paginación");

        var imgPrimera = DialogoVistaPreviaReporte.renderizarPagina(print, 0, 1.0f);
        var imgUltima = DialogoVistaPreviaReporte.renderizarPagina(print, paginasPreview - 1, 1.25f);
        assertTrue(imgPrimera.getWidth() > 0 && imgPrimera.getHeight() > 0);
        assertTrue(imgUltima.getWidth() > imgPrimera.getWidth(), "El zoom 125% debe producir mayor resolución");

        // 2. Exportar el mismo ResultadoReporte a PDF después de previsualizar y verificar coincidencia exacta
        File pdf = DIR_SALIDA.resolve("membresias_multipagina.pdf").toFile();
        reporteService.exportarAPdf(resultado, pdf);

        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertEquals(paginasPreview, doc.getNumberOfPages(),
                    "La cantidad de páginas del PDF debe coincidir exactamente con la vista previa");
            String texto = new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
            assertTrue(texto.contains("Miembro Prueba 1"));
            assertTrue(texto.contains("Miembro Prueba 45"));
            assertTrue(texto.contains("Activos: " + activos));
            assertTrue(texto.contains("Vencidos: " + vencidos));
        }
    }

    private String extraerTextoPdf(File archivoPdf) throws Exception {
        assertTrue(archivoPdf.exists() && archivoPdf.length() > 1000, "El PDF debe haberse generado con contenido");
        try (PDDocument doc = Loader.loadPDF(archivoPdf)) {
            assertTrue(doc.getNumberOfPages() >= 1, "El PDF debe tener al menos una página");
            return new PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
        }
    }
}

package org.example.titanathletics.report;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.example.titanathletics.dao.ReporteDAO;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.PlanMembresia;
import org.example.titanathletics.service.ReglaNegocioException;

import java.io.File;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Servicio encargado de consultar los cuatro reportes desde {@link ReporteDAO}
 * y compilar/exportar las plantillas JRXML de JasperReports 7.0.8 a PDF.
 */
public class ReporteService {

    private static final DateTimeFormatter FMT_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FMT_GENERACION = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final ReporteDAO reporteDAO = new ReporteDAO();

    public ResultadoReporte generarMembresias(PlanMembresia plan, LocalDate fechaCorte, String filtroEstado) {
        if (fechaCorte == null) {
            throw new ReglaNegocioException("Debe seleccionar una fecha de corte.");
        }
        String estadoNormalizado = filtroEstado != null ? filtroEstado : "TODOS";
        Long planId = plan != null ? plan.getId() : null;

        List<FilaMembresia> filas = reporteDAO.consultarMembresias(planId, fechaCorte, estadoNormalizado);

        int activos = (int) filas.stream().filter(f -> "Activo".equalsIgnoreCase(f.getEstado())).count();
        int vencidos = (int) filas.stream().filter(f -> "Vencido".equalsIgnoreCase(f.getEstado())).count();

        String etiquetaEstado = switch (estadoNormalizado.toUpperCase()) {
            case "ACTIVO" -> "Activas";
            case "VENCIDO" -> "Vencidas";
            default -> "Todas (Activas y Vencidas)";
        };
        String etiquetaPlan = plan != null ? plan.getNombre() : "Todos los planes";
        String filtros = "Plan: " + etiquetaPlan
                + " | Fecha de corte: " + fechaCorte.format(FMT_FECHA)
                + " | Estado: " + etiquetaEstado;

        Map<String, Object> params = new HashMap<>();
        params.put("titulo", "Reporte de Membresías Activas y Vencidas");
        params.put("filtrosAplicados", filtros);
        params.put("fechaGeneracion", LocalDateTime.now().format(FMT_GENERACION));
        params.put("totalRegistros", filas.size());
        params.put("totalActivos", activos);
        params.put("totalVencidos", vencidos);
        params.put("sinResultados", filas.isEmpty());

        String resumen = "Total: " + filas.size()
                + " · Activos: " + activos
                + " · Vencidos: " + vencidos
                + " (excluye membresías que aún no iniciaban al " + fechaCorte.format(FMT_FECHA) + ")";

        return new ResultadoReporte(TipoReporte.MEMBRESIAS, filas, params, resumen);
    }

    public ResultadoReporte generarReservasPorClase(ClaseDeportiva claseSeleccionada) {
        if (claseSeleccionada == null || claseSeleccionada.getId() == null) {
            throw new ReglaNegocioException("Debe seleccionar una clase deportiva para consultar sus reservas.");
        }

        ClaseDeportiva claseActual = reporteDAO.obtenerClase(claseSeleccionada.getId());
        if (claseActual == null) {
            throw new ReglaNegocioException("La clase seleccionada ya no existe.");
        }

        List<FilaReservaClase> filas = reporteDAO.consultarReservasPorClase(claseActual.getId());
        int cupoMaximo = claseActual.getCupoMaximo();
        int totalReservado = filas.size();
        int cuposDisponibles = Math.max(0, cupoMaximo - totalReservado);

        String filtros = "Clase: " + claseActual.getActividad()
                + " | Instructor: " + claseActual.getInstructor()
                + " | Fecha: " + claseActual.getFechaFormateada()
                + " " + claseActual.getHoraFormateada();

        Map<String, Object> params = new HashMap<>();
        params.put("titulo", "Reporte de Reservas Confirmadas por Clase");
        params.put("filtrosAplicados", filtros);
        params.put("fechaGeneracion", LocalDateTime.now().format(FMT_GENERACION));
        params.put("actividad", claseActual.getActividad());
        params.put("instructor", claseActual.getInstructor());
        params.put("fechaClase", claseActual.getFechaFormateada());
        params.put("horaClase", claseActual.getHoraFormateada());
        params.put("cupoMaximo", cupoMaximo);
        params.put("totalReservado", totalReservado);
        params.put("cuposDisponibles", cuposDisponibles);
        params.put("sinResultados", filas.isEmpty());

        String resumen = "Fecha y hora: " + claseActual.getFechaFormateada() + " " + claseActual.getHoraFormateada()
                + " · Cupo máximo: " + cupoMaximo
                + " · Total reservado: " + totalReservado
                + " · Cupos disponibles: " + cuposDisponibles;

        return new ResultadoReporte(TipoReporte.RESERVAS_POR_CLASE, filas, params, resumen);
    }

    public ResultadoReporte generarControlAsistencia(LocalDate fechaDesde, LocalDate fechaHasta, ClaseDeportiva clase) {
        validarRangoFechas(fechaDesde, fechaHasta);
        Long claseId = clase != null ? clase.getId() : null;

        List<FilaAsistencia> filas = reporteDAO.consultarControlAsistencia(fechaDesde, fechaHasta, claseId);

        int presentes = (int) filas.stream().filter(f -> "Presente".equalsIgnoreCase(f.getAsistencia())).count();
        int ausentes = (int) filas.stream().filter(f -> "Ausente".equalsIgnoreCase(f.getAsistencia())).count();
        int pendientes = (int) filas.stream().filter(f -> "Pendiente".equalsIgnoreCase(f.getAsistencia())).count();

        String etiquetaClase = clase != null
                ? clase.getActividad() + " (" + clase.getFechaFormateada() + " " + clase.getHoraFormateada() + ")"
                : "Todas las clases";
        String filtros = "Período: " + fechaDesde.format(FMT_FECHA) + " al " + fechaHasta.format(FMT_FECHA)
                + " (inclusivo) | Clase: " + etiquetaClase;

        Map<String, Object> params = new HashMap<>();
        params.put("titulo", "Reporte de Control de Asistencia");
        params.put("filtrosAplicados", filtros);
        params.put("fechaGeneracion", LocalDateTime.now().format(FMT_GENERACION));
        params.put("totalRegistros", filas.size());
        params.put("totalPresentes", presentes);
        params.put("totalAusentes", ausentes);
        params.put("totalPendientes", pendientes);
        params.put("sinResultados", filas.isEmpty());

        String resumen = "Confirmadas: " + filas.size()
                + " · Presentes: " + presentes
                + " · Ausentes: " + ausentes
                + " · Pendientes: " + pendientes;

        return new ResultadoReporte(TipoReporte.CONTROL_ASISTENCIA, filas, params, resumen);
    }

    public ResultadoReporte generarResumenActividad(LocalDate fechaDesde, LocalDate fechaHasta) {
        validarRangoFechas(fechaDesde, fechaHasta);

        List<FilaResumenActividad> filas = reporteDAO.consultarResumenActividad(fechaDesde, fechaHasta);

        long miembrosActivos = filas.size() > 0 ? filas.get(0).getTotal() : 0L;
        long clasesProgramadas = filas.size() > 1 ? filas.get(1).getTotal() : 0L;
        long reservasRegistradas = filas.size() > 2 ? filas.get(2).getTotal() : 0L;

        String filtros = "Período inclusivo: " + fechaDesde.format(FMT_FECHA)
                + " al " + fechaHasta.format(FMT_FECHA);

        Map<String, Object> params = new HashMap<>();
        params.put("titulo", "Resumen de Actividad del Período");
        params.put("filtrosAplicados", filtros);
        params.put("fechaGeneracion", LocalDateTime.now().format(FMT_GENERACION));
        params.put("miembrosActivosCierre", miembrosActivos);
        params.put("clasesProgramadas", clasesProgramadas);
        params.put("reservasRegistradas", reservasRegistradas);
        params.put("sinResultados", filas.isEmpty());

        String resumen = "Miembros activos al cierre: " + miembrosActivos
                + " · Clases programadas: " + clasesProgramadas
                + " · Reservas registradas (confirmadas y canceladas): " + reservasRegistradas;

        return new ResultadoReporte(TipoReporte.RESUMEN_ACTIVIDAD, filas, params, resumen);
    }

    /**
     * Compila la plantilla JRXML desde los recursos Maven y la llena con JRBeanCollectionDataSource
     * usando exactamente los mismos filtros y datos mostrados en pantalla.
     * Este {@link JasperPrint} se reutiliza tanto para la vista previa como para la exportación a PDF.
     */
    public JasperPrint construirJasperPrint(ResultadoReporte resultado) {
        if (resultado == null) {
            throw new ReglaNegocioException("Primero consulte un reporte antes de previsualizar o exportar.");
        }

        String rutaPlantilla = resultado.getTipo().getRutaPlantilla();
        try (InputStream stream = ReporteService.class.getResourceAsStream(rutaPlantilla)) {
            if (stream == null) {
                throw new ReglaNegocioException("No se encontró la plantilla JRXML en recursos: " + rutaPlantilla);
            }

            JasperReport plantillaCompilada = JasperCompileManager.compileReport(stream);
            JRBeanCollectionDataSource dataSource = new JRBeanCollectionDataSource(resultado.getFilas());
            Map<String, Object> parametrosCopia = new HashMap<>(resultado.getParametros());
            return JasperFillManager.fillReport(
                    plantillaCompilada,
                    parametrosCopia,
                    dataSource
            );
        } catch (JRException ex) {
            throw new ReglaNegocioException("Error al compilar o llenar la plantilla del reporte: " + ex.getMessage(), ex);
        } catch (ReglaNegocioException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ReglaNegocioException("No se pudo construir el reporte: " + ex.getMessage(), ex);
        }
    }

    /**
     * Compila y llena la plantilla JRXML mediante {@link #construirJasperPrint(ResultadoReporte)}
     * y exporta el archivo PDF en la ruta seleccionada.
     */
    public void exportarAPdf(ResultadoReporte resultado, File archivoDestino) {
        if (resultado == null) {
            throw new ReglaNegocioException("Primero consulte un reporte antes de exportar.");
        }
        if (archivoDestino == null) {
            throw new ReglaNegocioException("Seleccione una ruta válida para guardar el PDF.");
        }
        JasperPrint print = construirJasperPrint(resultado);
        exportarAPdf(print, archivoDestino);
    }

    /**
     * Exporta a PDF un {@link JasperPrint} ya generado.
     */
    public void exportarAPdf(JasperPrint jasperPrint, File archivoDestino) {
        if (jasperPrint == null) {
            throw new ReglaNegocioException("No hay un reporte compilado para exportar.");
        }
        if (archivoDestino == null) {
            throw new ReglaNegocioException("Seleccione una ruta válida para guardar el PDF.");
        }
        try {
            JasperExportManager.exportReportToPdfFile(jasperPrint, archivoDestino.getAbsolutePath());
        } catch (JRException ex) {
            throw new ReglaNegocioException("Error al exportar el reporte PDF: " + ex.getMessage(), ex);
        } catch (Exception ex) {
            throw new ReglaNegocioException("No se pudo generar el archivo PDF: " + ex.getMessage(), ex);
        }
    }

    private void validarRangoFechas(LocalDate fechaDesde, LocalDate fechaHasta) {
        if (fechaDesde == null || fechaHasta == null) {
            throw new ReglaNegocioException("Debe seleccionar las fechas Desde y Hasta del período.");
        }
        if (fechaDesde.isAfter(fechaHasta)) {
            throw new ReglaNegocioException("La fecha Desde no puede ser posterior a la fecha Hasta.");
        }
    }
}

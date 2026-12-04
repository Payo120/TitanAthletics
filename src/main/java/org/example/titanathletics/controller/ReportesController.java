package org.example.titanathletics.controller;

import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.StringConverter;
import net.sf.jasperreports.engine.JasperPrint;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.PlanMembresia;
import org.example.titanathletics.report.FilaAsistencia;
import org.example.titanathletics.report.FilaMembresia;
import org.example.titanathletics.report.FilaReservaClase;
import org.example.titanathletics.report.FilaResumenActividad;
import org.example.titanathletics.report.ReporteService;
import org.example.titanathletics.report.ResultadoReporte;
import org.example.titanathletics.report.TipoReporte;
import org.example.titanathletics.service.ClaseDeportivaService;
import org.example.titanathletics.service.PlanMembresiaService;
import org.example.titanathletics.service.ReglaNegocioException;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Controlador de la vista unificada de Reportes con filtros dinámicos,
 * vista previa en TableView y exportación PDF vía JasperReports 7.0.8.
 */
public class ReportesController {

    @FXML private ComboBox<TipoReporte> cmbTipoReporte;

    @FXML private VBox boxFiltroPlan;
    @FXML private ComboBox<PlanMembresia> cmbFiltroPlan;

    @FXML private VBox boxFiltroFechaCorte;
    @FXML private DatePicker dpFechaCorte;

    @FXML private VBox boxFiltroEstado;
    @FXML private ComboBox<String> cmbFiltroEstado;

    @FXML private VBox boxFiltroFechaDesde;
    @FXML private DatePicker dpFechaDesde;

    @FXML private VBox boxFiltroFechaHasta;
    @FXML private DatePicker dpFechaHasta;

    @FXML private VBox boxFiltroClase;
    @FXML private Label lblFiltroClase;
    @FXML private ComboBox<ClaseDeportiva> cmbFiltroClase;

    @FXML private Label lblAvisoFiltros;
    @FXML private Label lblResumenReporte;
    @FXML private TableView<Object> tblResultados;

    private final ReporteService reporteService = new ReporteService();
    private final PlanMembresiaService planService = new PlanMembresiaService();
    private final ClaseDeportivaService claseService = new ClaseDeportivaService();

    private List<ClaseDeportiva> clasesDisponibles = new ArrayList<>();
    private ResultadoReporte resultadoActual;
    private boolean filtrosModificados;
    private boolean actualizandoControles;

    @FXML
    public void initialize() {
        actualizandoControles = true;

        cmbTipoReporte.setItems(FXCollections.observableArrayList(TipoReporte.values()));
        cmbTipoReporte.setValue(TipoReporte.MEMBRESIAS);

        cmbFiltroEstado.setItems(FXCollections.observableArrayList("Todos", "Activas", "Vencidas"));
        cmbFiltroEstado.setValue("Todos");

        dpFechaCorte.setValue(LocalDate.now());
        dpFechaDesde.setValue(LocalDate.now().minusDays(30));
        dpFechaHasta.setValue(LocalDate.now().plusDays(7));

        configurarConvertidoresCombos();
        cargarCatalogosFiltros();
        configurarVisibilidadFiltros(TipoReporte.MEMBRESIAS);

        // Registrar listeners para exigir nueva consulta si cambia cualquier filtro antes de exportar.
        cmbTipoReporte.valueProperty().addListener((obs, ant, nuevo) -> {
            if (!actualizandoControles && nuevo != null) {
                configurarVisibilidadFiltros(nuevo);
                marcarFiltrosModificados();
            }
        });
        cmbFiltroPlan.valueProperty().addListener((obs, ant, n) -> marcarSiCorresponde());
        dpFechaCorte.valueProperty().addListener((obs, ant, n) -> marcarSiCorresponde());
        cmbFiltroEstado.valueProperty().addListener((obs, ant, n) -> marcarSiCorresponde());
        dpFechaDesde.valueProperty().addListener((obs, ant, n) -> marcarSiCorresponde());
        dpFechaHasta.valueProperty().addListener((obs, ant, n) -> marcarSiCorresponde());
        cmbFiltroClase.valueProperty().addListener((obs, ant, n) -> marcarSiCorresponde());

        tblResultados.setPlaceholder(new Label("No se encontraron registros para los filtros seleccionados."));
        actualizandoControles = false;

        consultar();
    }

    @FXML
    public void consultar() {
        TipoReporte tipo = cmbTipoReporte.getValue();
        if (tipo == null) {
            AlertaUtil.mostrarAdvertencia("Tipo requerido", "Seleccione un tipo de reporte.");
            return;
        }

        try {
            ResultadoReporte resultado = switch (tipo) {
                case MEMBRESIAS -> reporteService.generarMembresias(
                        cmbFiltroPlan.getValue(),
                        dpFechaCorte.getValue(),
                        mapearFiltroEstado(cmbFiltroEstado.getValue())
                );
                case RESERVAS_POR_CLASE -> reporteService.generarReservasPorClase(
                        cmbFiltroClase.getValue()
                );
                case CONTROL_ASISTENCIA -> reporteService.generarControlAsistencia(
                        dpFechaDesde.getValue(),
                        dpFechaHasta.getValue(),
                        cmbFiltroClase.getValue()
                );
                case RESUMEN_ACTIVIDAD -> reporteService.generarResumenActividad(
                        dpFechaDesde.getValue(),
                        dpFechaHasta.getValue()
                );
            };

            resultadoActual = resultado;
            filtrosModificados = false;
            ocultarAvisoFiltros();

            lblResumenReporte.setText(resultado.getResumenPantalla());
            construirColumnasTabla(tipo);
            tblResultados.setItems(FXCollections.observableArrayList(resultado.getFilas()));
        } catch (ReglaNegocioException ex) {
            AlertaUtil.mostrarAdvertencia("Validación de filtros", ex.getMessage());
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error al consultar reporte", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    @FXML
    public void vistaPrevia() {
        if (!validarResultadosActualizados("previsualizar")) {
            return;
        }

        try {
            JasperPrint jasperPrint = reporteService.construirJasperPrint(resultadoActual);
            Window ventana = tblResultados.getScene() != null ? tblResultados.getScene().getWindow() : null;
            DialogoVistaPreviaReporte.mostrar(ventana, resultadoActual, jasperPrint, this::exportarPdf);
        } catch (ReglaNegocioException ex) {
            AlertaUtil.mostrarError("Error en vista previa", ex.getMessage());
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error en vista previa", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    @FXML
    public void exportarPdf() {
        // Regla obligatoria: si el usuario cambió algún filtro, debe actualizar los resultados antes de exportar.
        if (!validarResultadosActualizados("exportar a PDF")) {
            return;
        }

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Exportar reporte a PDF");
        chooser.setInitialFileName(resultadoActual.getTipo().getNombreArchivoSugerido());
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Documento PDF (*.pdf)", "*.pdf"));

        Window ventana = tblResultados.getScene() != null ? tblResultados.getScene().getWindow() : null;
        File archivo = chooser.showSaveDialog(ventana);
        if (archivo == null) {
            return;
        }

        try {
            reporteService.exportarAPdf(resultadoActual, archivo);
            AlertaUtil.mostrarInfo(
                    "PDF exportado correctamente",
                    "El reporte se guardó en:\n" + archivo.getAbsolutePath()
            );
        } catch (ReglaNegocioException ex) {
            AlertaUtil.mostrarError("Error al exportar PDF", ex.getMessage());
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error al exportar PDF", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    private boolean validarResultadosActualizados(String accion) {
        if (resultadoActual == null || filtrosModificados) {
            AlertaUtil.mostrarAdvertencia(
                    "Actualización requerida",
                    "Los filtros fueron modificados o aún no se han consultado los resultados.\n\n"
                            + "Presione primero el botón 'Consultar resultados' para que los datos coincidan exactamente antes de "
                            + accion + "."
            );
            return false;
        }
        return true;
    }

    private void cargarCatalogosFiltros() {
        try {
            List<PlanMembresia> planes = new ArrayList<>();
            planes.add(null); // Representa "Todos los planes"
            planes.addAll(planService.listarTodos());
            cmbFiltroPlan.setItems(FXCollections.observableArrayList(planes));
            cmbFiltroPlan.setValue(null);

            clasesDisponibles = claseService.listarTodas();
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    private void configurarConvertidoresCombos() {
        cmbFiltroPlan.setConverter(new StringConverter<>() {
            @Override
            public String toString(PlanMembresia plan) {
                return plan == null ? "Todos los planes" : plan.getNombre();
            }

            @Override
            public PlanMembresia fromString(String s) {
                return null;
            }
        });

        cmbFiltroClase.setConverter(new StringConverter<>() {
            @Override
            public String toString(ClaseDeportiva clase) {
                return clase == null ? "Todas las clases" : clase.toString();
            }

            @Override
            public ClaseDeportiva fromString(String s) {
                return null;
            }
        });
    }

    private void configurarVisibilidadFiltros(TipoReporte tipo) {
        boolean anterior = actualizandoControles;
        actualizandoControles = true;

        mostrarCaja(boxFiltroPlan, tipo == TipoReporte.MEMBRESIAS);
        mostrarCaja(boxFiltroFechaCorte, tipo == TipoReporte.MEMBRESIAS);
        mostrarCaja(boxFiltroEstado, tipo == TipoReporte.MEMBRESIAS);

        boolean usaPeriodo = tipo == TipoReporte.CONTROL_ASISTENCIA || tipo == TipoReporte.RESUMEN_ACTIVIDAD;
        mostrarCaja(boxFiltroFechaDesde, usaPeriodo);
        mostrarCaja(boxFiltroFechaHasta, usaPeriodo);

        boolean usaClase = tipo == TipoReporte.RESERVAS_POR_CLASE || tipo == TipoReporte.CONTROL_ASISTENCIA;
        mostrarCaja(boxFiltroClase, usaClase);

        if (tipo == TipoReporte.RESERVAS_POR_CLASE) {
            lblFiltroClase.setText("Clase deportiva (obligatoria)");
            cmbFiltroClase.setItems(FXCollections.observableArrayList(clasesDisponibles));
            if (!clasesDisponibles.isEmpty()) {
                cmbFiltroClase.setValue(clasesDisponibles.get(0));
            } else {
                cmbFiltroClase.setValue(null);
            }
        } else if (tipo == TipoReporte.CONTROL_ASISTENCIA) {
            lblFiltroClase.setText("Clase deportiva (opcional)");
            List<ClaseDeportiva> opciones = new ArrayList<>();
            opciones.add(null); // Todas las clases
            opciones.addAll(clasesDisponibles);
            cmbFiltroClase.setItems(FXCollections.observableArrayList(opciones));
            cmbFiltroClase.setValue(null);
        }

        actualizandoControles = anterior;
    }

    private void mostrarCaja(VBox caja, boolean visible) {
        caja.setVisible(visible);
        caja.setManaged(visible);
    }

    private void marcarSiCorresponde() {
        if (!actualizandoControles) {
            marcarFiltrosModificados();
        }
    }

    private void marcarFiltrosModificados() {
        filtrosModificados = true;
        lblAvisoFiltros.setVisible(true);
        lblAvisoFiltros.setManaged(true);
    }

    private void ocultarAvisoFiltros() {
        lblAvisoFiltros.setVisible(false);
        lblAvisoFiltros.setManaged(false);
    }

    private String mapearFiltroEstado(String seleccion) {
        if ("Activas".equals(seleccion)) {
            return "ACTIVO";
        }
        if ("Vencidas".equals(seleccion)) {
            return "VENCIDO";
        }
        return "TODOS";
    }

    private void construirColumnasTabla(TipoReporte tipo) {
        tblResultados.getColumns().clear();

        switch (tipo) {
            case MEMBRESIAS -> {
                tblResultados.getColumns().addAll(
                        columnaTexto("Miembro", f -> ((FilaMembresia) f).getMiembro()),
                        columnaTexto("Documento", f -> ((FilaMembresia) f).getDocumento()),
                        columnaTexto("Plan", f -> ((FilaMembresia) f).getPlan()),
                        columnaTexto("Fecha inicio", f -> ((FilaMembresia) f).getFechaInicio()),
                        columnaTexto("Fecha fin", f -> ((FilaMembresia) f).getFechaFin()),
                        columnaTexto("Estado", f -> ((FilaMembresia) f).getEstado())
                );
            }
            case RESERVAS_POR_CLASE -> {
                tblResultados.getColumns().addAll(
                        columnaTexto("Miembro", f -> ((FilaReservaClase) f).getMiembro()),
                        columnaTexto("Documento", f -> ((FilaReservaClase) f).getDocumento()),
                        columnaTexto("Plan", f -> ((FilaReservaClase) f).getPlan()),
                        columnaTexto("Fecha de registro", f -> ((FilaReservaClase) f).getFechaRegistro()),
                        columnaTexto("Asistencia", f -> ((FilaReservaClase) f).getAsistencia())
                );
            }
            case CONTROL_ASISTENCIA -> {
                tblResultados.getColumns().addAll(
                        columnaTexto("Fecha", f -> ((FilaAsistencia) f).getFecha()),
                        columnaTexto("Hora", f -> ((FilaAsistencia) f).getHora()),
                        columnaTexto("Clase", f -> ((FilaAsistencia) f).getClase()),
                        columnaTexto("Miembro", f -> ((FilaAsistencia) f).getMiembro()),
                        columnaTexto("Documento", f -> ((FilaAsistencia) f).getDocumento()),
                        columnaTexto("Asistencia", f -> ((FilaAsistencia) f).getAsistencia())
                );
            }
            case RESUMEN_ACTIVIDAD -> {
                TableColumn<Object, Number> colTotal = new TableColumn<>("Total");
                colTotal.setMaxWidth(140.0);
                colTotal.setMinWidth(100.0);
                colTotal.setCellValueFactory(c -> new SimpleLongProperty(((FilaResumenActividad) c.getValue()).getTotal()));

                tblResultados.getColumns().addAll(
                        columnaTexto("Indicador", f -> ((FilaResumenActividad) f).getIndicador()),
                        columnaTexto("Definición aplicada", f -> ((FilaResumenActividad) f).getCriterio()),
                        colTotal
                );
            }
        }
    }

    private TableColumn<Object, String> columnaTexto(
            String titulo,
            java.util.function.Function<Object, String> extractor
    ) {
        TableColumn<Object, String> col = new TableColumn<>(titulo);
        col.setCellValueFactory(c -> new SimpleStringProperty(extractor.apply(c.getValue())));
        return col;
    }
}

package org.example.titanathletics.controller;

import javafx.application.Platform;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.stage.Window;
import org.example.titanathletics.integracion.ConfiguracionGoogleForms;
import org.example.titanathletics.integracion.GoogleFormsApiClient;
import org.example.titanathletics.integracion.QuickChartQrClient;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.service.ClaseDeportivaService;
import org.example.titanathletics.service.ReglaNegocioException;
import org.example.titanathletics.service.ResultadoSincronizacionQr;
import org.example.titanathletics.service.SincronizacionReservasQrService;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Controlador del módulo de Clases Deportivas.
 * Incluye la generación de códigos QR de solicitud (QuickChart + Google Forms)
 * y la sincronización de solicitudes al pulsar «Actualizar».
 */
public class ClasesController {

    private static final DateTimeFormatter FMT_HORA = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter FMT_RELOJ = DateTimeFormatter.ofPattern("HH:mm:ss");

    @FXML private Label lblModoFormulario;
    @FXML private TextField txtActividad;
    @FXML private TextField txtInstructor;
    @FXML private DatePicker dpFecha;
    @FXML private TextField txtHora;
    @FXML private TextField txtCupoMaximo;
    @FXML private Label lblNotaHorario;
    @FXML private TextField txtBuscar;
    @FXML private Button btnMostrarQr;
    @FXML private Button btnActualizar;
    @FXML private Label lblEstadoSincronizacion;

    @FXML private TableView<ClaseDeportiva> tblClases;
    @FXML private TableColumn<ClaseDeportiva, String> colActividad;
    @FXML private TableColumn<ClaseDeportiva, String> colInstructor;
    @FXML private TableColumn<ClaseDeportiva, String> colFecha;
    @FXML private TableColumn<ClaseDeportiva, String> colHora;
    @FXML private TableColumn<ClaseDeportiva, Number> colCupoMaximo;
    @FXML private TableColumn<ClaseDeportiva, Number> colConfirmadas;
    @FXML private TableColumn<ClaseDeportiva, Number> colDisponibles;

    private final ClaseDeportivaService claseService = new ClaseDeportivaService();
    private final QuickChartQrClient quickChartClient = new QuickChartQrClient();
    private final SincronizacionReservasQrService sincronizacionService = new SincronizacionReservasQrService();
    private final AtomicBoolean actualizacionEnCurso = new AtomicBoolean(false);

    private ClaseDeportiva claseSeleccionada;

    @FXML
    public void initialize() {
        colActividad.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getActividad()));
        colInstructor.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getInstructor()));
        colFecha.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFechaFormateada()));
        colHora.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getHoraFormateada()));
        colCupoMaximo.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getCupoMaximo()));
        colConfirmadas.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getReservasConfirmadas()));
        colDisponibles.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getCupoDisponible()));

        colDisponibles.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Number item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    int disp = item.intValue();
                    setText(disp == 0 ? "0 (Llena)" : String.valueOf(disp));
                    setStyle(disp == 0
                            ? "-fx-text-fill: #DC2626; -fx-font-weight: bold;"
                            : "-fx-text-fill: #15803D; -fx-font-weight: bold;");
                }
            }
        });

        tblClases.setPlaceholder(new Label("No hay clases deportivas registradas."));
        tblClases.getSelectionModel().selectedItemProperty().addListener((obs, ant, actual) -> {
            if (actual != null) {
                cargarEnFormulario(actual);
            }
            actualizarEstadoBotonQr(actual);
        });

        dpFecha.setValue(LocalDate.now().plusDays(1));
        txtHora.setText("08:00");
        txtBuscar.setOnAction(e -> buscar());
        actualizarEstadoBotonQr(null);
        cargarTabla("");
    }

    @FXML
    public void guardar() {
        LocalDate fecha = dpFecha.getValue();
        LocalTime hora = parsearHora(txtHora.getText());
        Integer cupo = parsearEnteroPositivo(txtCupoMaximo.getText());

        if (fecha == null) {
            AlertaUtil.mostrarAdvertencia("Fecha requerida", "Seleccione una fecha para la clase deportiva.");
            return;
        }
        if (hora == null) {
            AlertaUtil.mostrarAdvertencia("Hora inválida", "Ingrese una hora válida en formato 24 horas (por ejemplo, 08:00 o 18:30).");
            return;
        }
        if (cupo == null) {
            AlertaUtil.mostrarAdvertencia("Cupo inválido", "Ingrese un número entero mayor que cero para el cupo máximo.");
            return;
        }

        try {
            if (claseSeleccionada == null) {
                claseService.crear(txtActividad.getText(), txtInstructor.getText(), fecha, hora, cupo);
                AlertaUtil.mostrarInfo("Clase programada", "La clase deportiva se registró correctamente.");
            } else {
                claseService.actualizar(
                        claseSeleccionada.getId(),
                        txtActividad.getText(),
                        txtInstructor.getText(),
                        fecha,
                        hora,
                        cupo
                );
                AlertaUtil.mostrarInfo("Clase actualizada", "Los cambios de la clase se guardaron correctamente.");
            }
            limpiarFormulario();
            cargarTabla(txtBuscar.getText());
        } catch (ReglaNegocioException ex) {
            AlertaUtil.mostrarAdvertencia("Validación", ex.getMessage());
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error al guardar", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    @FXML
    public void eliminar() {
        ClaseDeportiva objetivo = obtenerClaseSeleccionada();
        if (objetivo == null) {
            AlertaUtil.mostrarAdvertencia("Selección requerida", "Seleccione una clase de la tabla para eliminarla.");
            return;
        }

        boolean confirmado = AlertaUtil.confirmar(
                "Eliminar clase",
                "¿Desea eliminar la clase \"" + objetivo.getActividad() + "\" del " + objetivo.getFechaFormateada() + "?"
        );
        if (!confirmado) {
            return;
        }

        try {
            claseService.eliminar(objetivo.getId());
            AlertaUtil.mostrarInfo("Clase eliminada", "La clase deportiva se eliminó correctamente.");
            limpiarFormulario();
            cargarTabla(txtBuscar.getText());
        } catch (ReglaNegocioException ex) {
            AlertaUtil.mostrarAdvertencia("No se puede eliminar", ex.getMessage());
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error al eliminar", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    @FXML
    public void mostrarQrParaReservar() {
        ClaseDeportiva objetivo = obtenerClaseSeleccionada();
        if (!esClaseElegibleParaQr(objetivo)) {
            AlertaUtil.mostrarAdvertencia(
                    "Clase no disponible para QR",
                    "Seleccione una clase futura que todavía tenga al menos un cupo disponible."
            );
            actualizarEstadoBotonQr(objetivo);
            return;
        }

        try {
            ConfiguracionGoogleForms config = ConfiguracionGoogleForms.cargar();
            String urlFormulario = config.construirUrlFormularioPrerrellenado(objetivo);
            Window owner = tblClases.getScene() != null ? tblClases.getScene().getWindow() : null;
            DialogoQrReserva.mostrar(owner, objetivo, urlFormulario, quickChartClient);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            AlertaUtil.mostrarAdvertencia("Configuración de Google Forms", ex.getMessage());
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error al preparar el QR", ex.getMessage());
        }
    }

    @FXML
    public void actualizar() {
        if (!actualizacionEnCurso.compareAndSet(false, true)) {
            return;
        }

        String filtroActual = txtBuscar.getText();
        Long idSeleccionadoPrevio = obtenerClaseSeleccionada() != null ? obtenerClaseSeleccionada().getId() : null;

        btnActualizar.setDisable(true);
        btnActualizar.setText("Actualizando...");
        actualizarBannerEstado("Consultando solicitudes de Google Forms y recargando cupos...", "hint-label");

        CompletableFuture.supplyAsync(() -> ejecutarActualizacionEnSegundoPlano(filtroActual))
                .whenComplete((resultado, errorInesperado) -> Platform.runLater(() -> {
                    try {
                        if (errorInesperado != null) {
                            Throwable causa = errorInesperado.getCause() != null ? errorInesperado.getCause() : errorInesperado;
                            actualizarBannerEstado("Error al actualizar: " + AlertaUtil.resumirErrorConexion(causa), "warning-banner");
                            AlertaUtil.mostrarError("Error al actualizar", AlertaUtil.resumirErrorConexion(causa));
                            return;
                        }

                        if (resultado.errorLocal() != null) {
                            actualizarBannerEstado("No se pudieron recargar las clases desde PostgreSQL.", "warning-banner");
                            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(resultado.errorLocal()));
                            return;
                        }

                        aplicarListaClases(resultado.clases(), idSeleccionadoPrevio);
                        String hora = LocalTime.now().format(FMT_RELOJ);

                        if (!resultado.googleConfigurado()) {
                            String aviso = "Cupos locales actualizados (" + hora + "). " + resultado.mensajeConfiguracion();
                            actualizarBannerEstado(aviso, "hint-label");
                            return;
                        }

                        ResultadoSincronizacionQr sync = resultado.resultadoSync();
                        String resumen = sync.construirResumenBreve();
                        if (sync.huboErrorTemporal()) {
                            actualizarBannerEstado(resumen + " (" + hora + ")", "warning-banner");
                            AlertaUtil.mostrarAdvertencia("Conexión con Google Forms", resumen);
                        } else if (sync.getRechazadas() > 0) {
                            actualizarBannerEstado(resumen + " (" + hora + ")", "warning-banner");
                            AlertaUtil.mostrarAdvertencia("Resultado de sincronización", construirDetalleAlerta(sync));
                        } else if (sync.getConfirmadas() > 0) {
                            actualizarBannerEstado(resumen + " (" + hora + ")", "info-banner");
                            AlertaUtil.mostrarInfo("Reservas sincronizadas", construirDetalleAlerta(sync));
                        } else {
                            actualizarBannerEstado(resumen + " Cupos actualizados (" + hora + ").", "hint-label");
                        }
                    } finally {
                        btnActualizar.setDisable(false);
                        btnActualizar.setText("Actualizar");
                        actualizacionEnCurso.set(false);
                    }
                }));
    }

    @FXML
    public void buscar() {
        cargarTabla(txtBuscar.getText());
    }

    @FXML
    public void limpiarBusqueda() {
        txtBuscar.clear();
        cargarTabla("");
    }

    @FXML
    public void limpiarFormulario() {
        claseSeleccionada = null;
        lblModoFormulario.setText("Programar nueva clase");
        txtActividad.clear();
        txtInstructor.clear();
        dpFecha.setValue(LocalDate.now().plusDays(1));
        txtHora.setText("08:00");
        txtCupoMaximo.clear();
        dpFecha.setDisable(false);
        txtHora.setDisable(false);
        lblNotaHorario.setText("Al reprogramar una clase con reservas confirmadas se vuelve a verificar la vigencia de los inscritos.");
        tblClases.getSelectionModel().clearSelection();
        actualizarEstadoBotonQr(null);
    }

    private ResultadoActualizacion ejecutarActualizacionEnSegundoPlano(String filtro) {
        ResultadoSincronizacionQr resultadoSync = null;
        boolean googleConfigurado = false;
        String mensajeConfiguracion = null;

        try {
            ConfiguracionGoogleForms config = ConfiguracionGoogleForms.cargar();
            if (config.estaListaParaSincronizar()) {
                googleConfigurado = true;
                GoogleFormsApiClient formsClient = new GoogleFormsApiClient(config);
                resultadoSync = sincronizacionService.sincronizar(config.getFormId(), formsClient);
            } else {
                try {
                    config.validarParaSincronizar();
                } catch (IllegalStateException ex) {
                    mensajeConfiguracion = ex.getMessage();
                }
            }
        } catch (Exception ex) {
            googleConfigurado = true;
            resultadoSync = ResultadoSincronizacionQr.conErrorTemporal(ex.getMessage());
        }

        // Siempre recargamos las clases y cupos locales desde PostgreSQL, incluso si Google falló.
        try {
            List<ClaseDeportiva> clases = claseService.buscar(filtro);
            return new ResultadoActualizacion(clases, resultadoSync, googleConfigurado, mensajeConfiguracion, null);
        } catch (Exception exLocal) {
            return new ResultadoActualizacion(List.of(), resultadoSync, googleConfigurado, mensajeConfiguracion, exLocal);
        }
    }

    private void aplicarListaClases(List<ClaseDeportiva> clases, Long idSeleccionadoPrevio) {
        tblClases.setItems(FXCollections.observableArrayList(clases));
        if (idSeleccionadoPrevio != null) {
            for (ClaseDeportiva c : clases) {
                if (idSeleccionadoPrevio.equals(c.getId())) {
                    tblClases.getSelectionModel().select(c);
                    cargarEnFormulario(c);
                    actualizarEstadoBotonQr(c);
                    return;
                }
            }
        }
        actualizarEstadoBotonQr(tblClases.getSelectionModel().getSelectedItem());
    }

    private void cargarEnFormulario(ClaseDeportiva clase) {
        claseSeleccionada = clase;
        lblModoFormulario.setText("Editando clase #" + clase.getId());
        txtActividad.setText(clase.getActividad());
        txtInstructor.setText(clase.getInstructor());
        dpFecha.setValue(clase.getFecha());
        txtHora.setText(clase.getHoraFormateada());
        txtCupoMaximo.setText(String.valueOf(clase.getCupoMaximo()));

        boolean yaInicio = clase.yaInicio(LocalDateTime.now());
        dpFecha.setDisable(yaInicio);
        txtHora.setDisable(yaInicio);
        if (yaInicio) {
            lblNotaHorario.setText("Esta clase ya inició: se conserva su fecha y hora originales. Puede actualizar actividad, instructor o cupo.");
        } else {
            lblNotaHorario.setText(
                    "Confirmadas: " + clase.getReservasConfirmadas()
                            + " · Cupo disponible: " + clase.getCupoDisponible()
                            + ". No puede reducir el cupo por debajo de las reservas confirmadas."
            );
        }
    }

    private void cargarTabla(String filtro) {
        Long idPrevio = obtenerClaseSeleccionada() != null ? obtenerClaseSeleccionada().getId() : null;
        try {
            aplicarListaClases(claseService.buscar(filtro), idPrevio);
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    private ClaseDeportiva obtenerClaseSeleccionada() {
        ClaseDeportiva seleccionada = tblClases.getSelectionModel().getSelectedItem();
        return seleccionada != null ? seleccionada : claseSeleccionada;
    }

    private boolean esClaseElegibleParaQr(ClaseDeportiva clase) {
        return clase != null
                && clase.getId() != null
                && !clase.yaInicio(LocalDateTime.now())
                && clase.getCupoDisponible() > 0;
    }

    private void actualizarEstadoBotonQr(ClaseDeportiva clase) {
        if (btnMostrarQr != null) {
            btnMostrarQr.setDisable(!esClaseElegibleParaQr(clase));
        }
    }

    private void actualizarBannerEstado(String texto, String claseEstilo) {
        if (lblEstadoSincronizacion == null) {
            return;
        }
        lblEstadoSincronizacion.getStyleClass().removeAll("hint-label", "info-banner", "warning-banner");
        lblEstadoSincronizacion.getStyleClass().add(claseEstilo);
        lblEstadoSincronizacion.setText(texto);
    }

    private static String construirDetalleAlerta(ResultadoSincronizacionQr sync) {
        StringBuilder sb = new StringBuilder();
        sb.append(sync.construirResumenBreve());
        if (!sync.getDetallesConfirmadas().isEmpty()) {
            sb.append("\n\nConfirmadas:");
            for (String d : sync.getDetallesConfirmadas()) {
                sb.append("\n• ").append(d);
            }
        }
        if (!sync.getDetallesRechazadas().isEmpty()) {
            sb.append("\n\nRechazadas:");
            for (String d : sync.getDetallesRechazadas()) {
                sb.append("\n• ").append(d);
            }
        }
        return sb.toString();
    }

    private LocalTime parsearHora(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(texto.trim(), FMT_HORA);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private Integer parsearEnteroPositivo(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            int valor = Integer.parseInt(texto.trim());
            return valor > 0 ? valor : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private record ResultadoActualizacion(
            List<ClaseDeportiva> clases,
            ResultadoSincronizacionQr resultadoSync,
            boolean googleConfigurado,
            String mensajeConfiguracion,
            Exception errorLocal
    ) {
    }
}

package org.example.titanathletics.controller;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.stage.Window;
import javafx.util.Duration;
import org.example.titanathletics.integracion.ConfiguracionGoogleForms;
import org.example.titanathletics.integracion.FuenteRespuestasFormulario;
import org.example.titanathletics.integracion.QuickChartQrClient;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.service.ClaseDeportivaService;
import org.example.titanathletics.service.ReglaNegocioException;
import org.example.titanathletics.service.ResultadoSincronizacionQr;
import org.example.titanathletics.service.SincronizacionReservasQrService;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Controlador del módulo de Clases Deportivas.
 * Carga las clases futuras disponibles desde PostgreSQL, genera su código QR con QuickChart
 * directamente dentro del FXML (y en ventana ampliada) y sincroniza en tiempo real las
 * solicitudes recibidas desde Google Forms API.
 */
public class ClasesController {

    private static final DateTimeFormatter FMT_HORA = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter FMT_RELOJ = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final double INTERVALO_TIEMPO_REAL_SEG = 10.0;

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
    @FXML private CheckBox chkSyncAutomatico;
    @FXML private Label lblEstadoSincronizacion;

    @FXML private ImageView imgQrPreview;
    @FXML private ProgressIndicator piQrPreview;
    @FXML private Label lblQrPlaceholder;
    @FXML private Label lblPreviewTitulo;
    @FXML private Label lblPreviewCupoChip;
    @FXML private Label lblPreviewClaseDatos;
    @FXML private Label lblPreviewFormularioDatos;
    @FXML private Label lblPreviewUrlQr;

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
    private final Map<String, Image> cacheQrPreview = new ConcurrentHashMap<>();

    private Timeline timerTiempoReal;
    private ClaseDeportiva claseSeleccionada;
    private String ultimaUrlQrSolicitada;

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
            actualizarVistaPreviaQr(actual);
        });

        dpFecha.setValue(LocalDate.now().plusDays(1));
        txtHora.setText("08:00");
        txtBuscar.setOnAction(e -> buscar());

        cargarTablaInicial();
        configurarCicloTiempoReal();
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
        ejecutarSincronizacion(true);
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
        actualizarVistaPreviaQr(null);
    }

    private void configurarCicloTiempoReal() {
        timerTiempoReal = new Timeline(
                new KeyFrame(Duration.seconds(INTERVALO_TIEMPO_REAL_SEG), e -> {
                    if (chkSyncAutomatico != null && chkSyncAutomatico.isSelected()) {
                        ejecutarSincronizacion(false);
                    }
                })
        );
        timerTiempoReal.setCycleCount(Animation.INDEFINITE);

        if (chkSyncAutomatico != null) {
            chkSyncAutomatico.selectedProperty().addListener((obs, ant, activo) -> {
                if (activo) {
                    if (tblClases.getScene() != null && timerTiempoReal.getStatus() != Animation.Status.RUNNING) {
                        timerTiempoReal.play();
                    }
                    ejecutarSincronizacion(false);
                } else {
                    timerTiempoReal.stop();
                    actualizarBannerEstado("Sincronización automática en pausa. Use «Actualizar» cuando desee consultar Google Forms.", "hint-label");
                }
            });
        }

        // Arranca el ciclo solo cuando la vista está montada en una escena real y lo detiene al salir de la pestaña.
        tblClases.sceneProperty().addListener((obs, escenaAnt, escenaNueva) -> {
            if (escenaNueva == null) {
                timerTiempoReal.stop();
            } else {
                Platform.runLater(() -> {
                    ultimaUrlQrSolicitada = null;
                    actualizarVistaPreviaQr(obtenerClaseSeleccionada());
                });
                if (chkSyncAutomatico == null || chkSyncAutomatico.isSelected()) {
                    timerTiempoReal.play();
                    Platform.runLater(() -> ejecutarSincronizacion(false));
                }
            }
        });
    }

    private void ejecutarSincronizacion(boolean esManual) {
        if (!actualizacionEnCurso.compareAndSet(false, true)) {
            return;
        }

        String filtroActual = txtBuscar.getText();
        Long idSeleccionadoPrevio = obtenerClaseSeleccionada() != null ? obtenerClaseSeleccionada().getId() : null;

        if (esManual) {
            btnActualizar.setDisable(true);
            btnActualizar.setText("Actualizando...");
            actualizarBannerEstado("Consultando solicitudes de Google Forms y recargando cupos...", "hint-label");
        }

        CompletableFuture.supplyAsync(() -> ejecutarActualizacionEnSegundoPlano(filtroActual))
                .whenComplete((resultado, errorInesperado) -> Platform.runLater(() -> {
                    try {
                        if (errorInesperado != null) {
                            Throwable causa = errorInesperado.getCause() != null ? errorInesperado.getCause() : errorInesperado;
                            actualizarBannerEstado("Error al actualizar: " + AlertaUtil.resumirErrorConexion(causa), "warning-banner");
                            if (esManual) {
                                AlertaUtil.mostrarError("Error al actualizar", AlertaUtil.resumirErrorConexion(causa));
                            }
                            return;
                        }

                        if (resultado.errorLocal() != null) {
                            actualizarBannerEstado("No se pudieron recargar las clases desde PostgreSQL.", "warning-banner");
                            if (esManual) {
                                AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(resultado.errorLocal()));
                            }
                            return;
                        }

                        aplicarListaClases(resultado.clases(), idSeleccionadoPrevio, true);
                        String hora = LocalTime.now().format(FMT_RELOJ);

                        if (!resultado.googleConfigurado()) {
                            String aviso = esManual
                                    ? "Cupos actualizados (" + hora + ") · QR listo para reservar (sync Google Forms opcional: requiere OAuth local)."
                                    : "Cupos actualizados (" + hora + ") · QR listo para reservar.";
                            actualizarBannerEstado(aviso, "hint-label");
                            return;
                        }

                        ResultadoSincronizacionQr sync = resultado.resultadoSync();
                        String resumen = sync.construirResumenBreve();
                        String prefijo = esManual ? "" : "Tiempo real (" + hora + "): ";

                        if (sync.huboErrorTemporal()) {
                            actualizarBannerEstado(prefijo + resumen, "warning-banner");
                            if (esManual) {
                                AlertaUtil.mostrarAdvertencia("Conexión con Google Forms", resumen);
                            }
                        } else if (sync.getRechazadas() > 0 && sync.getConfirmadas() == 0) {
                            actualizarBannerEstado(prefijo + resumen, "warning-banner");
                            if (esManual) {
                                AlertaUtil.mostrarAdvertencia("Resultado de sincronización", construirDetalleAlerta(sync));
                            }
                        } else if (sync.getConfirmadas() > 0) {
                            actualizarBannerEstado(prefijo + resumen, "info-banner");
                            if (esManual) {
                                AlertaUtil.mostrarInfo("Reservas sincronizadas", construirDetalleAlerta(sync));
                            }
                        } else {
                            actualizarBannerEstado(
                                    (esManual ? resumen + " Cupos actualizados (" + hora + ")." : "En tiempo real (" + hora + "): sin solicitudes nuevas."),
                                    "hint-label"
                            );
                        }
                    } finally {
                        if (esManual) {
                            btnActualizar.setDisable(false);
                            btnActualizar.setText("Actualizar");
                        }
                        actualizacionEnCurso.set(false);
                    }
                }));
    }

    private void cargarTablaInicial() {
        try {
            List<ClaseDeportiva> clases = claseService.buscar("");
            aplicarListaClases(clases, null, true);
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    private ResultadoActualizacion ejecutarActualizacionEnSegundoPlano(String filtro) {
        ResultadoSincronizacionQr resultadoSync = null;
        boolean googleConfigurado = false;
        String mensajeConfiguracion = null;

        try {
            ConfiguracionGoogleForms config = ConfiguracionGoogleForms.cargar();
            if (config.estaListaParaSincronizar()) {
                googleConfigurado = true;
                FuenteRespuestasFormulario fuente = config.crearFuenteRespuestas();
                resultadoSync = sincronizacionService.sincronizar(config.getFormId(), fuente);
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

    private void aplicarListaClases(
            List<ClaseDeportiva> clases,
            Long idSeleccionadoPrevio,
            boolean autoseleccionarDisponible
    ) {
        tblClases.setItems(FXCollections.observableArrayList(clases));

        if (idSeleccionadoPrevio != null) {
            for (ClaseDeportiva c : clases) {
                if (idSeleccionadoPrevio.equals(c.getId())) {
                    tblClases.getSelectionModel().select(c);
                    cargarEnFormulario(c);
                    actualizarEstadoBotonQr(c);
                    actualizarVistaPreviaQr(c);
                    return;
                }
            }
        }

        if (autoseleccionarDisponible) {
            for (ClaseDeportiva c : clases) {
                if (esClaseElegibleParaQr(c)) {
                    tblClases.getSelectionModel().select(c);
                    cargarEnFormulario(c);
                    actualizarEstadoBotonQr(c);
                    actualizarVistaPreviaQr(c);
                    return;
                }
            }
        }

        ClaseDeportiva actual = tblClases.getSelectionModel().getSelectedItem();
        actualizarEstadoBotonQr(actual);
        actualizarVistaPreviaQr(actual);
    }

    private void actualizarVistaPreviaQr(ClaseDeportiva clase) {
        if (lblPreviewTitulo == null) {
            return;
        }
        if (clase == null || clase.getId() == null) {
            ultimaUrlQrSolicitada = null;
            lblPreviewTitulo.setText("QR y formulario en tiempo real");
            lblPreviewCupoChip.setText("Sin selección");
            actualizarEstiloChip(lblPreviewCupoChip, "stat-chip");
            lblPreviewClaseDatos.setText("Seleccione una clase futura con cupos libres para generar el QR en tiempo real.");
            lblPreviewFormularioDatos.setText("Google Form: correo verificado, clase prerrellenada y alta automática de nuevos miembros (Nombre, Documento, Teléfono y Plan).");
            lblPreviewUrlQr.setText("QuickChart QR -> Google Forms (funciona con Wi-Fi o datos móviles).");
            mostrarPlaceholderQr("Sin clase seleccionada");
            return;
        }

        lblPreviewTitulo.setText("Clase #" + clase.getId() + " · " + clase.getActividad());
        lblPreviewClaseDatos.setText(
                "Instructor: " + clase.getInstructor()
                        + "   ·   Fecha: " + clase.getFechaFormateada()
                        + "   ·   Hora: " + clase.getHoraFormateada()
                        + "   ·   Confirmadas: " + clase.getReservasConfirmadas()
                        + " de " + clase.getCupoMaximo()
        );

        boolean yaInicio = clase.yaInicio(LocalDateTime.now());
        int disponibles = clase.getCupoDisponible();

        if (yaInicio) {
            ultimaUrlQrSolicitada = null;
            lblPreviewCupoChip.setText("Ya inició");
            actualizarEstiloChip(lblPreviewCupoChip, "stat-chip-warn");
            lblPreviewFormularioDatos.setText("Esta clase ya comenzó; no admite nuevas reservas por QR.");
            lblPreviewUrlQr.setText("Seleccione una clase futura para habilitar su código QR.");
            mostrarPlaceholderQr("Clase ya iniciada");
            return;
        }

        if (disponibles <= 0) {
            ultimaUrlQrSolicitada = null;
            lblPreviewCupoChip.setText("0 cupos (Llena)");
            actualizarEstiloChip(lblPreviewCupoChip, "stat-chip-danger");
            lblPreviewFormularioDatos.setText("Esta clase alcanzó su cupo máximo; solo liberando una reserva volverá a aceptar QR.");
            lblPreviewUrlQr.setText("Sin QR disponible mientras el cupo esté completo.");
            mostrarPlaceholderQr("Clase llena (0 cupos)");
            return;
        }

        lblPreviewCupoChip.setText(disponibles == 1 ? "1 cupo libre" : disponibles + " cupos libres");
        actualizarEstiloChip(lblPreviewCupoChip, disponibles == 1 ? "stat-chip-warn" : "stat-chip-ok");

        ConfiguracionGoogleForms config = ConfiguracionGoogleForms.cargar();
        try {
            String urlFormulario = config.construirUrlFormularioPrerrellenado(clase);
            lblPreviewFormularioDatos.setText(
                    "Prerrellenado -> ID: " + clase.getId()
                            + " | Detalle: " + ConfiguracionGoogleForms.construirDescripcionClase(clase)
                            + " | Campos de miembro nuevo: Nombre completo, Documento, Teléfono y Plan."
            );
            lblPreviewUrlQr.setText("Enlace QR activo (Google Forms + QuickChart). Pulsa «Ampliar QR para reservar» para mostrarlo grande en recepción.");
            cargarImagenQrPreviewAsync(urlFormulario);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            ultimaUrlQrSolicitada = null;
            lblPreviewFormularioDatos.setText("Configuración pendiente: " + ex.getMessage());
            lblPreviewUrlQr.setText("Configure config/google-forms.local.properties para mostrar el QR.");
            mostrarPlaceholderQr("Falta configurar plantilla Form");
        }
    }

    private void cargarImagenQrPreviewAsync(String urlFormulario) {
        if (urlFormulario.equals(ultimaUrlQrSolicitada) && imgQrPreview.isVisible()) {
            return;
        }
        ultimaUrlQrSolicitada = urlFormulario;

        Image enCache = cacheQrPreview.get(urlFormulario);
        if (enCache != null) {
            mostrarImagenQr(enCache);
            return;
        }

        imgQrPreview.setVisible(false);
        lblQrPlaceholder.setVisible(false);
        piQrPreview.setVisible(true);

        // Si aún no está en una escena visible (ej. pruebas FXML), solo solicitamos el QR en pantalla real o cache.
        if (tblClases.getScene() == null) {
            piQrPreview.setVisible(false);
            mostrarPlaceholderQr("Vista previa QR lista");
            return;
        }

        quickChartClient.generarQrPngAsync(urlFormulario).whenComplete((pngBytes, error) -> Platform.runLater(() -> {
            if (!urlFormulario.equals(ultimaUrlQrSolicitada)) {
                return;
            }
            piQrPreview.setVisible(false);
            if (error != null) {
                mostrarPlaceholderQr("No se pudo cargar QR (QuickChart)");
                return;
            }
            Image img = new Image(new ByteArrayInputStream(pngBytes));
            cacheQrPreview.put(urlFormulario, img);
            mostrarImagenQr(img);
        }));
    }

    private void mostrarImagenQr(Image img) {
        piQrPreview.setVisible(false);
        lblQrPlaceholder.setVisible(false);
        imgQrPreview.setImage(img);
        imgQrPreview.setVisible(true);
    }

    private void mostrarPlaceholderQr(String mensaje) {
        piQrPreview.setVisible(false);
        imgQrPreview.setVisible(false);
        lblQrPlaceholder.setText(mensaje);
        lblQrPlaceholder.setVisible(true);
    }

    private static void actualizarEstiloChip(Label chip, String claseEstilo) {
        chip.getStyleClass().removeAll("stat-chip", "stat-chip-ok", "stat-chip-warn", "stat-chip-danger");
        chip.getStyleClass().add(claseEstilo);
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
            aplicarListaClases(claseService.buscar(filtro), idPrevio, false);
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

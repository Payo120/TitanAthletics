package org.example.titanathletics.controller;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import org.example.titanathletics.model.Miembro;
import org.example.titanathletics.model.PlanMembresia;
import org.example.titanathletics.service.MiembroService;
import org.example.titanathletics.service.PlanMembresiaService;
import org.example.titanathletics.service.ReglaNegocioException;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Controlador del módulo de Miembros.
 */
public class MiembrosController {

    private static final DateTimeFormatter FMT_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @FXML private Label lblModoFormulario;
    @FXML private TextField txtNombreCompleto;
    @FXML private TextField txtDocumento;
    @FXML private TextField txtTelefono;
    @FXML private TextField txtCorreo;
    @FXML private ComboBox<PlanMembresia> cmbPlan;
    @FXML private DatePicker dpFechaInicio;
    @FXML private TextField txtFechaFin;
    @FXML private Label lblEstadoVigencia;
    @FXML private TextField txtBuscar;

    @FXML private TableView<Miembro> tblMiembros;
    @FXML private TableColumn<Miembro, String> colNombre;
    @FXML private TableColumn<Miembro, String> colDocumento;
    @FXML private TableColumn<Miembro, String> colPlan;
    @FXML private TableColumn<Miembro, String> colInicio;
    @FXML private TableColumn<Miembro, String> colFin;
    @FXML private TableColumn<Miembro, String> colEstado;
    @FXML private TableColumn<Miembro, String> colTelefono;

    private final MiembroService miembroService = new MiembroService();
    private final PlanMembresiaService planService = new PlanMembresiaService();

    private Miembro miembroSeleccionado;
    private boolean cargandoFormulario;

    @FXML
    public void initialize() {
        colNombre.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getNombreCompleto()));
        colDocumento.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDocumento()));
        colPlan.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getNombrePlan()));
        colInicio.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFechaInicio().format(FMT_FECHA)));
        colFin.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFechaFin().format(FMT_FECHA)));
        colEstado.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEstadoActual()));
        colTelefono.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getTelefono() != null ? c.getValue().getTelefono() : ""
        ));

        colEstado.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(item);
                    switch (item) {
                        case "Vigente" -> setStyle("-fx-text-fill: #15803D; -fx-font-weight: bold;");
                        case "Vencido" -> setStyle("-fx-text-fill: #DC2626; -fx-font-weight: bold;");
                        default -> setStyle("-fx-text-fill: #B45309; -fx-font-weight: bold;");
                    }
                }
            }
        });

        tblMiembros.setPlaceholder(new Label("No se encontraron miembros registrados."));
        tblMiembros.getSelectionModel().selectedItemProperty().addListener((obs, ant, actual) -> {
            if (actual != null) {
                cargarEnFormulario(actual);
            }
        });

        cmbPlan.valueProperty().addListener((obs, ant, nuevo) -> actualizarVistaPreviaVigencia());
        dpFechaInicio.valueProperty().addListener((obs, ant, nueva) -> actualizarVistaPreviaVigencia());
        txtBuscar.setOnAction(e -> buscar());

        dpFechaInicio.setValue(LocalDate.now());
        cargarPlanes();
        cargarTabla("");
        actualizarVistaPreviaVigencia();
    }

    @FXML
    public void guardar() {
        PlanMembresia plan = cmbPlan.getValue();
        if (plan == null) {
            AlertaUtil.mostrarAdvertencia("Plan requerido", "Seleccione un plan de membresía para el miembro.");
            return;
        }
        LocalDate fechaInicio = dpFechaInicio.getValue();
        if (fechaInicio == null) {
            AlertaUtil.mostrarAdvertencia("Fecha requerida", "Seleccione la fecha de inicio de la membresía.");
            return;
        }

        try {
            if (miembroSeleccionado == null) {
                miembroService.crear(
                        txtNombreCompleto.getText(),
                        txtDocumento.getText(),
                        txtTelefono.getText(),
                        txtCorreo.getText(),
                        plan.getId(),
                        fechaInicio
                );
                AlertaUtil.mostrarInfo("Miembro registrado", "El miembro y su vigencia fueron guardados correctamente.");
            } else {
                miembroService.actualizar(
                        miembroSeleccionado.getId(),
                        txtNombreCompleto.getText(),
                        txtDocumento.getText(),
                        txtTelefono.getText(),
                        txtCorreo.getText(),
                        plan.getId(),
                        fechaInicio
                );
                AlertaUtil.mostrarInfo("Miembro actualizado", "Los datos del miembro se actualizaron correctamente.");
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
        Miembro objetivo = tblMiembros.getSelectionModel().getSelectedItem();
        if (objetivo == null) {
            objetivo = miembroSeleccionado;
        }
        if (objetivo == null) {
            AlertaUtil.mostrarAdvertencia("Selección requerida", "Seleccione un miembro de la tabla para eliminarlo.");
            return;
        }

        boolean confirmado = AlertaUtil.confirmar(
                "Eliminar miembro",
                "¿Desea eliminar al miembro \"" + objetivo.getNombreCompleto() + "\"?"
        );
        if (!confirmado) {
            return;
        }

        try {
            miembroService.eliminar(objetivo.getId());
            AlertaUtil.mostrarInfo("Miembro eliminado", "El miembro se eliminó correctamente.");
            limpiarFormulario();
            cargarTabla(txtBuscar.getText());
        } catch (ReglaNegocioException ex) {
            AlertaUtil.mostrarAdvertencia("No se puede eliminar", ex.getMessage());
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error al eliminar", AlertaUtil.resumirErrorConexion(ex));
        }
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
        cargandoFormulario = true;
        miembroSeleccionado = null;
        lblModoFormulario.setText("Registrar nuevo miembro");
        txtNombreCompleto.clear();
        txtDocumento.clear();
        txtTelefono.clear();
        txtCorreo.clear();
        if (!cmbPlan.getItems().isEmpty()) {
            cmbPlan.getSelectionModel().selectFirst();
        }
        dpFechaInicio.setValue(LocalDate.now());
        tblMiembros.getSelectionModel().clearSelection();
        cargandoFormulario = false;
        actualizarVistaPreviaVigencia();
    }

    private void cargarEnFormulario(Miembro miembro) {
        cargandoFormulario = true;
        miembroSeleccionado = miembro;
        lblModoFormulario.setText("Editando miembro #" + miembro.getId());
        txtNombreCompleto.setText(miembro.getNombreCompleto());
        txtDocumento.setText(miembro.getDocumento());
        txtTelefono.setText(miembro.getTelefono() != null ? miembro.getTelefono() : "");
        txtCorreo.setText(miembro.getCorreo() != null ? miembro.getCorreo() : "");

        for (PlanMembresia p : cmbPlan.getItems()) {
            if (p.getId().equals(miembro.getPlan().getId())) {
                cmbPlan.setValue(p);
                break;
            }
        }
        dpFechaInicio.setValue(miembro.getFechaInicio());
        txtFechaFin.setText(miembro.getFechaFin().format(FMT_FECHA));
        lblEstadoVigencia.setText(
                "Estado actual: " + miembro.getEstadoActual()
                        + " · Vigencia guardada: " + miembro.getFechaInicio().format(FMT_FECHA)
                        + " al " + miembro.getFechaFin().format(FMT_FECHA)
        );
        cargandoFormulario = false;
    }

    private void actualizarVistaPreviaVigencia() {
        if (cargandoFormulario) {
            return;
        }
        PlanMembresia plan = cmbPlan.getValue();
        LocalDate inicio = dpFechaInicio.getValue();
        if (plan == null || inicio == null) {
            txtFechaFin.clear();
            lblEstadoVigencia.setText("Seleccione un plan y la fecha de inicio para calcular la vigencia.");
            return;
        }

        // Si estamos editando y no cambiaron plan ni fecha de inicio, conservamos la vigencia guardada.
        LocalDate fin;
        boolean conservarGuardada = miembroSeleccionado != null
                && miembroSeleccionado.getPlan().getId().equals(plan.getId())
                && miembroSeleccionado.getFechaInicio().equals(inicio);

        if (conservarGuardada) {
            fin = miembroSeleccionado.getFechaFin();
        } else {
            fin = MiembroService.calcularFechaFin(inicio, plan.getDuracionDias());
        }

        txtFechaFin.setText(fin.format(FMT_FECHA));
        LocalDate hoy = LocalDate.now();
        String estado;
        if (hoy.isBefore(inicio)) {
            estado = "No iniciada (aún no vigente)";
        } else if (hoy.isAfter(fin)) {
            estado = "Vencido";
        } else {
            estado = "Vigente";
        }
        lblEstadoVigencia.setText(
                "Estado hoy: " + estado + " · Del " + inicio.format(FMT_FECHA) + " al " + fin.format(FMT_FECHA) + " (inclusivo)"
        );
    }

    private void cargarPlanes() {
        try {
            List<PlanMembresia> planes = planService.listarTodos();
            cmbPlan.setItems(FXCollections.observableArrayList(planes));
            if (!planes.isEmpty()) {
                cmbPlan.getSelectionModel().selectFirst();
            }
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    private void cargarTabla(String filtro) {
        try {
            tblMiembros.setItems(FXCollections.observableArrayList(miembroService.buscar(filtro)));
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(ex));
        }
    }
}

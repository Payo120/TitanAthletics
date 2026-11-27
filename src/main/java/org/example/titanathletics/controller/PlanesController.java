package org.example.titanathletics.controller;

import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import org.example.titanathletics.model.PlanMembresia;
import org.example.titanathletics.service.PlanMembresiaService;
import org.example.titanathletics.service.ReglaNegocioException;

/**
 * Controlador del módulo de Planes de Membresía.
 */
public class PlanesController {

    @FXML private Label lblModoFormulario;
    @FXML private TextField txtNombre;
    @FXML private TextField txtDuracion;
    @FXML private TextArea txtDescripcion;
    @FXML private TextField txtBuscar;

    @FXML private TableView<PlanMembresia> tblPlanes;
    @FXML private TableColumn<PlanMembresia, Number> colId;
    @FXML private TableColumn<PlanMembresia, String> colNombre;
    @FXML private TableColumn<PlanMembresia, Number> colDuracion;
    @FXML private TableColumn<PlanMembresia, String> colDescripcion;

    private final PlanMembresiaService planService = new PlanMembresiaService();
    private PlanMembresia planSeleccionado;

    @FXML
    public void initialize() {
        colId.setCellValueFactory(c -> new SimpleLongProperty(c.getValue().getId()));
        colNombre.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getNombre()));
        colDuracion.setCellValueFactory(c -> new SimpleIntegerProperty(c.getValue().getDuracionDias()));
        colDescripcion.setCellValueFactory(c -> new SimpleStringProperty(
                c.getValue().getDescripcion() != null ? c.getValue().getDescripcion() : ""
        ));

        tblPlanes.setPlaceholder(new Label("No hay planes de membresía registrados."));

        tblPlanes.getSelectionModel().selectedItemProperty().addListener((obs, anterior, actual) -> {
            if (actual != null) {
                cargarEnFormulario(actual);
            }
        });

        txtBuscar.setOnAction(e -> buscar());
        cargarTabla("");
    }

    @FXML
    public void guardar() {
        Integer duracion = parsearEnteroPositivo(txtDuracion.getText());
        if (duracion == null) {
            AlertaUtil.mostrarAdvertencia("Duración inválida", "Ingrese un número entero mayor que cero para la duración en días.");
            return;
        }

        try {
            if (planSeleccionado == null) {
                planService.crear(txtNombre.getText(), duracion, txtDescripcion.getText());
                AlertaUtil.mostrarInfo("Plan registrado", "El plan de membresía se guardó correctamente.");
            } else {
                planService.actualizar(planSeleccionado.getId(), txtNombre.getText(), duracion, txtDescripcion.getText());
                AlertaUtil.mostrarInfo("Plan actualizado", "Los cambios del plan se guardaron correctamente.");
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
        PlanMembresia objetivo = tblPlanes.getSelectionModel().getSelectedItem();
        if (objetivo == null) {
            objetivo = planSeleccionado;
        }
        if (objetivo == null) {
            AlertaUtil.mostrarAdvertencia("Selección requerida", "Seleccione un plan de la tabla para eliminarlo.");
            return;
        }

        boolean confirmado = AlertaUtil.confirmar(
                "Eliminar plan",
                "¿Desea eliminar el plan \"" + objetivo.getNombre() + "\"?"
        );
        if (!confirmado) {
            return;
        }

        try {
            planService.eliminar(objetivo.getId());
            AlertaUtil.mostrarInfo("Plan eliminado", "El plan se eliminó correctamente.");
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
        planSeleccionado = null;
        lblModoFormulario.setText("Registrar nuevo plan");
        txtNombre.clear();
        txtDuracion.clear();
        txtDescripcion.clear();
        tblPlanes.getSelectionModel().clearSelection();
    }

    private void cargarEnFormulario(PlanMembresia plan) {
        planSeleccionado = plan;
        lblModoFormulario.setText("Editando plan #" + plan.getId());
        txtNombre.setText(plan.getNombre());
        txtDuracion.setText(String.valueOf(plan.getDuracionDias()));
        txtDescripcion.setText(plan.getDescripcion() != null ? plan.getDescripcion() : "");
    }

    private void cargarTabla(String filtro) {
        try {
            tblPlanes.setItems(FXCollections.observableArrayList(planService.buscar(filtro)));
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(ex));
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
}

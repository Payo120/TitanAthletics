package org.example.titanathletics.controller;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.EstadoAsistencia;
import org.example.titanathletics.model.Reserva;
import org.example.titanathletics.service.AsistenciaService;
import org.example.titanathletics.service.ReglaNegocioException;

import java.util.List;

/**
 * Controlador del módulo de Control de Asistencia.
 */
public class AsistenciaController {

    @FXML private ComboBox<ClaseDeportiva> cmbClaseIniciada;
    @FXML private Label lblDetalleClase;
    @FXML private Label lblTotalInscritos;
    @FXML private Label lblTotalPresentes;
    @FXML private Label lblTotalAusentes;
    @FXML private Label lblTotalPendientes;

    @FXML private TableView<Reserva> tblAsistencia;
    @FXML private TableColumn<Reserva, String> colMiembro;
    @FXML private TableColumn<Reserva, String> colDocumento;
    @FXML private TableColumn<Reserva, String> colPlan;
    @FXML private TableColumn<Reserva, String> colFechaRegistro;
    @FXML private TableColumn<Reserva, String> colAsistencia;

    private final AsistenciaService asistenciaService = new AsistenciaService();

    @FXML
    public void initialize() {
        colMiembro.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getNombreMiembro()));
        colDocumento.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDocumentoMiembro()));
        colPlan.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getMiembro().getNombrePlan()));
        colFechaRegistro.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFechaRegistroFormateada()));
        colAsistencia.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getAsistencia().getEtiqueta()));

        // Distingue visualmente Presente, Ausente y Pendiente.
        colAsistencia.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(item);
                    switch (item) {
                        case "Presente" -> setStyle("-fx-text-fill: #15803D; -fx-font-weight: bold;");
                        case "Ausente" -> setStyle("-fx-text-fill: #DC2626; -fx-font-weight: bold;");
                        default -> setStyle("-fx-text-fill: #B45309; -fx-font-weight: bold;");
                    }
                }
            }
        });

        tblAsistencia.setPlaceholder(new Label("No hay inscripciones confirmadas para la clase seleccionada."));
        cmbClaseIniciada.valueProperty().addListener((obs, ant, actual) -> cargarInscritos(actual, null));

        cargarClasesIniciadas();
    }

    @FXML
    public void cargarClasesIniciadas() {
        ClaseDeportiva anterior = cmbClaseIniciada.getValue();
        try {
            List<ClaseDeportiva> iniciadas = asistenciaService.listarClasesIniciadas();
            cmbClaseIniciada.setItems(FXCollections.observableArrayList(iniciadas));

            if (iniciadas.isEmpty()) {
                cmbClaseIniciada.setValue(null);
                tblAsistencia.setItems(FXCollections.observableArrayList());
                lblDetalleClase.setText("Todavía no hay clases que hayan iniciado.");
                actualizarResumen(List.of());
                return;
            }

            ClaseDeportiva seleccion = iniciadas.get(0);
            if (anterior != null) {
                for (ClaseDeportiva c : iniciadas) {
                    if (c.getId().equals(anterior.getId())) {
                        seleccion = c;
                        break;
                    }
                }
            }
            cmbClaseIniciada.setValue(seleccion);
            cargarInscritos(seleccion, null);
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    @FXML
    public void marcarPresente() {
        registrarAsistencia(EstadoAsistencia.PRESENTE);
    }

    @FXML
    public void marcarAusente() {
        registrarAsistencia(EstadoAsistencia.AUSENTE);
    }

    private void registrarAsistencia(EstadoAsistencia nuevoEstado) {
        Reserva seleccionada = tblAsistencia.getSelectionModel().getSelectedItem();
        if (seleccionada == null) {
            AlertaUtil.mostrarAdvertencia("Selección requerida", "Seleccione un miembro de la lista para marcar su asistencia.");
            return;
        }

        try {
            asistenciaService.registrarAsistencia(seleccionada.getId(), nuevoEstado);
            cargarInscritos(cmbClaseIniciada.getValue(), seleccionada.getId());
        } catch (ReglaNegocioException ex) {
            AlertaUtil.mostrarAdvertencia("Validación", ex.getMessage());
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error al guardar asistencia", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    private void cargarInscritos(ClaseDeportiva clase, Long seleccionarReservaId) {
        if (clase == null) {
            tblAsistencia.setItems(FXCollections.observableArrayList());
            actualizarResumen(List.of());
            return;
        }
        try {
            lblDetalleClase.setText(
                    "Actividad: " + clase.getActividad()
                            + " · Instructor: " + clase.getInstructor()
                            + " · Horario: " + clase.getFechaFormateada() + " " + clase.getHoraFormateada()
            );
            List<Reserva> confirmadas = asistenciaService.listarInscritosConfirmados(clase.getId());
            tblAsistencia.setItems(FXCollections.observableArrayList(confirmadas));
            actualizarResumen(confirmadas);

            if (seleccionarReservaId != null) {
                for (Reserva r : confirmadas) {
                    if (r.getId().equals(seleccionarReservaId)) {
                        tblAsistencia.getSelectionModel().select(r);
                        break;
                    }
                }
            }
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    private void actualizarResumen(List<Reserva> reservas) {
        long presentes = reservas.stream().filter(r -> r.getAsistencia() == EstadoAsistencia.PRESENTE).count();
        long ausentes = reservas.stream().filter(r -> r.getAsistencia() == EstadoAsistencia.AUSENTE).count();
        long pendientes = reservas.stream().filter(r -> r.getAsistencia() == EstadoAsistencia.PENDIENTE).count();

        lblTotalInscritos.setText("Confirmados: " + reservas.size());
        lblTotalPresentes.setText("Presentes: " + presentes);
        lblTotalAusentes.setText("Ausentes: " + ausentes);
        lblTotalPendientes.setText("Pendientes: " + pendientes);
    }
}

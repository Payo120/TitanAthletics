package org.example.titanathletics.controller;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.EstadoReserva;
import org.example.titanathletics.model.Miembro;
import org.example.titanathletics.model.Reserva;
import org.example.titanathletics.service.ClaseDeportivaService;
import org.example.titanathletics.service.MiembroService;
import org.example.titanathletics.service.ReglaNegocioException;
import org.example.titanathletics.service.ReservaService;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Controlador del módulo de Reservas (confirmación, reactivación y cancelación).
 */
public class ReservasController {

    private static final DateTimeFormatter FMT_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @FXML private TextField txtFiltroMiembro;
    @FXML private ComboBox<Miembro> cmbMiembro;
    @FXML private Label lblInfoMiembro;
    @FXML private TextField txtFiltroClase;
    @FXML private ComboBox<ClaseDeportiva> cmbClase;
    @FXML private Label lblInfoClase;

    @FXML private TextField txtBuscarReserva;
    @FXML private ComboBox<String> cmbFiltroEstado;

    @FXML private TableView<Reserva> tblReservas;
    @FXML private TableColumn<Reserva, String> colMiembro;
    @FXML private TableColumn<Reserva, String> colDocumento;
    @FXML private TableColumn<Reserva, String> colClase;
    @FXML private TableColumn<Reserva, String> colFechaClase;
    @FXML private TableColumn<Reserva, String> colHoraClase;
    @FXML private TableColumn<Reserva, String> colFechaRegistro;
    @FXML private TableColumn<Reserva, String> colEstado;
    @FXML private TableColumn<Reserva, String> colAsistencia;

    private final ReservaService reservaService = new ReservaService();
    private final MiembroService miembroService = new MiembroService();
    private final ClaseDeportivaService claseService = new ClaseDeportivaService();

    private List<Miembro> todosLosMiembros = new ArrayList<>();
    private List<ClaseDeportiva> todasLasClases = new ArrayList<>();

    @FXML
    public void initialize() {
        colMiembro.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getNombreMiembro()));
        colDocumento.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getDocumentoMiembro()));
        colClase.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getActividadClase()));
        colFechaClase.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFechaClaseFormateada()));
        colHoraClase.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getHoraClaseFormateada()));
        colFechaRegistro.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getFechaRegistroFormateada()));
        colEstado.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getEstado().getEtiqueta()));
        colAsistencia.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().getAsistencia().getEtiqueta()));

        colEstado.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("");
                } else {
                    setText(item);
                    setStyle("Confirmada".equals(item)
                            ? "-fx-text-fill: #15803D; -fx-font-weight: bold;"
                            : "-fx-text-fill: #DC2626; -fx-font-weight: bold;");
                }
            }
        });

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

        tblReservas.setPlaceholder(new Label("No hay reservas que coincidan con el filtro."));

        cmbFiltroEstado.setItems(FXCollections.observableArrayList("Todos los estados", "Confirmadas", "Canceladas"));
        cmbFiltroEstado.getSelectionModel().selectFirst();
        cmbFiltroEstado.setOnAction(e -> buscar());
        txtBuscarReserva.setOnAction(e -> buscar());

        txtFiltroMiembro.textProperty().addListener((obs, ant, texto) -> filtrarComboMiembros(texto));
        txtFiltroClase.textProperty().addListener((obs, ant, texto) -> filtrarComboClases(texto));

        cmbMiembro.valueProperty().addListener((obs, ant, m) -> actualizarInfoMiembro(m));
        cmbClase.valueProperty().addListener((obs, ant, c) -> actualizarInfoClase(c));

        recargarTodo();
    }

    @FXML
    public void confirmarReserva() {
        Miembro miembro = cmbMiembro.getValue();
        ClaseDeportiva clase = cmbClase.getValue();
        if (miembro == null) {
            AlertaUtil.mostrarAdvertencia("Miembro requerido", "Seleccione un miembro para confirmar la reserva.");
            return;
        }
        if (clase == null) {
            AlertaUtil.mostrarAdvertencia("Clase requerida", "Seleccione una clase deportiva para confirmar la reserva.");
            return;
        }

        try {
            reservaService.confirmarReserva(miembro.getId(), clase.getId());
            AlertaUtil.mostrarInfo(
                    "Reserva confirmada",
                    "Se confirmó la reserva de " + miembro.getNombreCompleto() + " en \"" + clase.getActividad() + "\"."
            );
            recargarTodoManteniendoSeleccion(miembro.getId(), clase.getId());
        } catch (ReglaNegocioException ex) {
            AlertaUtil.mostrarAdvertencia("No se pudo reservar", ex.getMessage());
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error al reservar", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    @FXML
    public void cancelarReserva() {
        Reserva seleccionada = tblReservas.getSelectionModel().getSelectedItem();
        if (seleccionada == null) {
            AlertaUtil.mostrarAdvertencia("Selección requerida", "Seleccione una reserva de la tabla para cancelarla.");
            return;
        }

        boolean confirmado = AlertaUtil.confirmar(
                "Cancelar reserva",
                "¿Desea cancelar la reserva de " + seleccionada.getNombreMiembro()
                        + " para \"" + seleccionada.getActividadClase() + "\"?"
        );
        if (!confirmado) {
            return;
        }

        try {
            reservaService.cancelarReserva(seleccionada.getId());
            AlertaUtil.mostrarInfo("Reserva cancelada", "La reserva fue cancelada y el cupo quedó disponible.");
            Long miembroId = cmbMiembro.getValue() != null ? cmbMiembro.getValue().getId() : null;
            Long claseId = cmbClase.getValue() != null ? cmbClase.getValue().getId() : null;
            recargarTodoManteniendoSeleccion(miembroId, claseId);
        } catch (ReglaNegocioException ex) {
            AlertaUtil.mostrarAdvertencia("No se puede cancelar", ex.getMessage());
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error al cancelar", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    @FXML
    public void buscar() {
        try {
            EstadoReserva estado = null;
            String seleccion = cmbFiltroEstado.getValue();
            if ("Confirmadas".equals(seleccion)) {
                estado = EstadoReserva.CONFIRMADA;
            } else if ("Canceladas".equals(seleccion)) {
                estado = EstadoReserva.CANCELADA;
            }
            tblReservas.setItems(FXCollections.observableArrayList(
                    reservaService.buscar(txtBuscarReserva.getText(), estado)
            ));
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de consulta", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    @FXML
    public void recargarTodo() {
        recargarTodoManteniendoSeleccion(null, null);
    }

    private void recargarTodoManteniendoSeleccion(Long miembroId, Long claseId) {
        try {
            todosLosMiembros = miembroService.listarTodos();
            todasLasClases = claseService.listarTodas();
            filtrarComboMiembros(txtFiltroMiembro.getText());
            filtrarComboClases(txtFiltroClase.getText());

            if (miembroId != null) {
                for (Miembro m : cmbMiembro.getItems()) {
                    if (m.getId().equals(miembroId)) {
                        cmbMiembro.setValue(m);
                        break;
                    }
                }
            }
            if (claseId != null) {
                for (ClaseDeportiva c : cmbClase.getItems()) {
                    if (c.getId().equals(claseId)) {
                        cmbClase.setValue(c);
                        break;
                    }
                }
            }

            actualizarInfoMiembro(cmbMiembro.getValue());
            actualizarInfoClase(cmbClase.getValue());
            buscar();
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    private void filtrarComboMiembros(String filtro) {
        String criterio = filtro == null ? "" : filtro.trim().toLowerCase();
        List<Miembro> filtrados = todosLosMiembros.stream()
                .filter(m -> criterio.isEmpty()
                        || m.getNombreCompleto().toLowerCase().contains(criterio)
                        || m.getDocumento().toLowerCase().contains(criterio))
                .toList();
        cmbMiembro.setItems(FXCollections.observableArrayList(filtrados));
        if (!filtrados.isEmpty() && cmbMiembro.getValue() == null) {
            cmbMiembro.getSelectionModel().selectFirst();
        }
    }

    private void filtrarComboClases(String filtro) {
        String criterio = filtro == null ? "" : filtro.trim().toLowerCase();
        List<ClaseDeportiva> filtradas = todasLasClases.stream()
                .filter(c -> criterio.isEmpty()
                        || c.getActividad().toLowerCase().contains(criterio)
                        || c.getInstructor().toLowerCase().contains(criterio)
                        || c.getFechaFormateada().contains(criterio))
                .toList();
        cmbClase.setItems(FXCollections.observableArrayList(filtradas));
        if (!filtradas.isEmpty() && cmbClase.getValue() == null) {
            // Prefiere seleccionar la primera clase futura si existe.
            LocalDateTime ahora = LocalDateTime.now();
            ClaseDeportiva futura = filtradas.stream()
                    .filter(c -> !c.yaInicio(ahora))
                    .findFirst()
                    .orElse(filtradas.get(0));
            cmbClase.setValue(futura);
        }
    }

    private void actualizarInfoMiembro(Miembro miembro) {
        if (miembro == null) {
            lblInfoMiembro.setText("Seleccione un miembro para consultar su vigencia.");
            return;
        }
        lblInfoMiembro.setText(
                "Plan: " + miembro.getNombrePlan()
                        + " · Vigencia: " + miembro.getFechaInicio().format(FMT_FECHA)
                        + " al " + miembro.getFechaFin().format(FMT_FECHA)
                        + " · Estado hoy: " + miembro.getEstadoActual()
        );
    }

    private void actualizarInfoClase(ClaseDeportiva clase) {
        if (clase == null) {
            lblInfoClase.setText("Seleccione una clase para verificar su horario y cupo disponible.");
            return;
        }
        String estadoTiempo = clase.yaInicio(LocalDateTime.now()) ? "Ya iniciada" : "Disponible para reservar";
        lblInfoClase.setText(
                estadoTiempo + " · Cupo disponible: " + clase.getCupoDisponible()
                        + " de " + clase.getCupoMaximo()
                        + " (Confirmadas: " + clase.getReservasConfirmadas() + ")"
        );
    }
}

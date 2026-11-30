package org.example.titanathletics.controller;

import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.service.ClaseDeportivaService;
import org.example.titanathletics.service.ReglaNegocioException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Controlador del módulo de Clases Deportivas.
 */
public class ClasesController {

    private static final DateTimeFormatter FMT_HORA = DateTimeFormatter.ofPattern("H:mm");

    @FXML private Label lblModoFormulario;
    @FXML private TextField txtActividad;
    @FXML private TextField txtInstructor;
    @FXML private DatePicker dpFecha;
    @FXML private TextField txtHora;
    @FXML private TextField txtCupoMaximo;
    @FXML private Label lblNotaHorario;
    @FXML private TextField txtBuscar;

    @FXML private TableView<ClaseDeportiva> tblClases;
    @FXML private TableColumn<ClaseDeportiva, String> colActividad;
    @FXML private TableColumn<ClaseDeportiva, String> colInstructor;
    @FXML private TableColumn<ClaseDeportiva, String> colFecha;
    @FXML private TableColumn<ClaseDeportiva, String> colHora;
    @FXML private TableColumn<ClaseDeportiva, Number> colCupoMaximo;
    @FXML private TableColumn<ClaseDeportiva, Number> colConfirmadas;
    @FXML private TableColumn<ClaseDeportiva, Number> colDisponibles;

    private final ClaseDeportivaService claseService = new ClaseDeportivaService();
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
        });

        dpFecha.setValue(LocalDate.now().plusDays(1));
        txtHora.setText("08:00");
        txtBuscar.setOnAction(e -> buscar());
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
        ClaseDeportiva objetivo = tblClases.getSelectionModel().getSelectedItem();
        if (objetivo == null) {
            objetivo = claseSeleccionada;
        }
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
        try {
            tblClases.setItems(FXCollections.observableArrayList(claseService.buscar(filtro)));
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error de carga", AlertaUtil.resumirErrorConexion(ex));
        }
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
}

package org.example.titanathletics.controller;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.StackPane;

import java.net.URL;
import java.util.List;

/**
 * Controlador de la ventana principal con barra lateral de navegación entre los seis módulos.
 */
public class MainController {

    @FXML private Button btnPlanes;
    @FXML private Button btnMiembros;
    @FXML private Button btnClases;
    @FXML private Button btnReservas;
    @FXML private Button btnAsistencia;
    @FXML private Button btnReportes;
    @FXML private Label lblTituloModulo;
    @FXML private Label lblSubtituloModulo;
    @FXML private ToggleButton btnTema;
    @FXML private StackPane contenedorPrincipal;

    private List<Button> botonesNavegacion;

    @FXML
    public void initialize() {
        botonesNavegacion = List.of(
                btnPlanes, btnMiembros, btnClases, btnReservas, btnAsistencia, btnReportes
        );
        sincronizarBotonTema(TemaUtil.esModoOscuro());
        mostrarPlanes();
    }

    @FXML
    public void alternarTema() {
        boolean oscuro = TemaUtil.alternar(btnTema != null ? btnTema.getScene() : null);
        sincronizarBotonTema(oscuro);
    }

    private void sincronizarBotonTema(boolean oscuro) {
        if (btnTema == null) {
            return;
        }
        btnTema.setSelected(oscuro);
        btnTema.setText(oscuro ? "Modo claro" : "Modo oscuro");
    }

    @FXML
    public void mostrarPlanes() {
        cargarVista(
                "/views/planes-view.fxml",
                btnPlanes,
                "Planes de Membresía",
                "Registre, edite, busque y elimine los planes ofrecidos por el centro deportivo."
        );
    }

    @FXML
    public void mostrarMiembros() {
        cargarVista(
                "/views/miembros-view.fxml",
                btnMiembros,
                "Miembros",
                "Gestione datos personales, asignación de plan y vigencia inclusiva de cada miembro."
        );
    }

    @FXML
    public void mostrarClases() {
        cargarVista(
                "/views/clases-view.fxml",
                btnClases,
                "Clases Deportivas",
                "Programe y actualice actividades, horarios, cupos máximos y disponibilidad en tiempo real."
        );
    }

    @FXML
    public void mostrarReservas() {
        cargarVista(
                "/views/reservas-view.fxml",
                btnReservas,
                "Reservas",
                "Confirme o cancele inscripciones validando vigencia de membresía y cupo concurrente."
        );
    }

    @FXML
    public void mostrarAsistencia() {
        cargarVista(
                "/views/asistencia-view.fxml",
                btnAsistencia,
                "Control de Asistencia",
                "Registre asistencia (Presente o Ausente) en clases que ya iniciaron."
        );
    }

    @FXML
    public void mostrarReportes() {
        cargarVista(
                "/views/reportes-view.fxml",
                btnReportes,
                "Reportes y Exportación PDF",
                "Consulte indicadores con JPQL parametrizado y exporte los resultados a PDF con JasperReports."
        );
    }

    private void cargarVista(String rutaFxml, Button botonActivo, String titulo, String subtitulo) {
        marcarBotonActivo(botonActivo);
        lblTituloModulo.setText(titulo);
        lblSubtituloModulo.setText(subtitulo);

        try {
            URL url = getClass().getResource(rutaFxml);
            if (url == null) {
                throw new IllegalStateException("No se encontró el archivo FXML: " + rutaFxml);
            }
            FXMLLoader loader = new FXMLLoader(url);
            Node vista = loader.load();
            contenedorPrincipal.getChildren().setAll(vista);
        } catch (Exception ex) {
            AlertaUtil.mostrarError("Error al cargar módulo", AlertaUtil.resumirErrorConexion(ex));
        }
    }

    private void marcarBotonActivo(Button activo) {
        for (Button boton : botonesNavegacion) {
            boton.getStyleClass().removeAll("nav-button", "nav-button-active");
            boton.getStyleClass().add(boton == activo ? "nav-button-active" : "nav-button");
        }
    }
}

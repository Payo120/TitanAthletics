package org.example.titanathletics.controller;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.example.titanathletics.integracion.QuickChartQrClient;
import org.example.titanathletics.model.ClaseDeportiva;

import java.io.ByteArrayInputStream;
import java.net.URL;

/**
 * Ventana modal de JavaFX que carga de forma asíncrona el código QR desde QuickChart
 * y lo muestra junto con el nombre, horario y cupos de la clase deportiva seleccionada.
 */
public final class DialogoQrReserva {

    private DialogoQrReserva() {
    }

    public static void mostrar(
            Window owner,
            ClaseDeportiva clase,
            String urlFormulario,
            QuickChartQrClient qrClient
    ) {
        Stage stage = new Stage();
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        } else {
            stage.initModality(Modality.APPLICATION_MODAL);
        }
        stage.setTitle("QR para solicitar reserva — " + clase.getActividad());
        stage.setResizable(false);

        Label lblTitulo = new Label(clase.getActividad());
        lblTitulo.getStyleClass().add("module-title");
        lblTitulo.setWrapText(true);

        Label lblHorario = new Label(
                "Fecha: " + clase.getFechaFormateada()
                        + "   ·   Hora: " + clase.getHoraFormateada()
                        + "   ·   Instructor: " + clase.getInstructor()
        );
        lblHorario.getStyleClass().add("module-subtitle");
        lblHorario.setWrapText(true);

        Label lblCupos = new Label(
                "Cupos disponibles: " + clase.getCupoDisponible() + " de " + clase.getCupoMaximo()
        );
        lblCupos.getStyleClass().add("stat-chip-ok");

        // Contenedor cuadrado para la imagen QR de 300x300 px
        StackPane contenedorQr = new StackPane();
        contenedorQr.setPrefSize(320, 320);
        contenedorQr.setMinSize(320, 320);
        contenedorQr.setMaxSize(320, 320);
        contenedorQr.setStyle(
                "-fx-background-color: #FFFFFF; -fx-border-color: #CBD5E1; "
                        + "-fx-border-radius: 10; -fx-background-radius: 10;"
        );

        ProgressIndicator indicadorCarga = new ProgressIndicator();
        indicadorCarga.setPrefSize(48, 48);

        Label lblEstadoQr = new Label("Generando código QR con QuickChart...");
        lblEstadoQr.getStyleClass().add("hint-label");
        lblEstadoQr.setWrapText(true);
        lblEstadoQr.setAlignment(Pos.CENTER);

        VBox boxCarga = new VBox(12, indicadorCarga, lblEstadoQr);
        boxCarga.setAlignment(Pos.CENTER);
        boxCarga.setPadding(new Insets(16));

        ImageView imgQr = new ImageView();
        imgQr.setFitWidth(300);
        imgQr.setFitHeight(300);
        imgQr.setPreserveRatio(true);
        imgQr.setSmooth(false);
        imgQr.setVisible(false);

        contenedorQr.getChildren().addAll(boxCarga, imgQr);

        Label lblInstruccion = new Label(
                "Escanea este código con el celular (funciona con Wi-Fi o datos móviles) para enviar tu "
                        + "solicitud con tu cuenta de Google. Luego recepción pulsa «Actualizar» para confirmar el cupo."
        );
        lblInstruccion.getStyleClass().add("info-banner");
        lblInstruccion.setWrapText(true);
        lblInstruccion.setMaxWidth(420);

        Button btnReintentar = new Button("Reintentar");
        btnReintentar.getStyleClass().add("btn-primary");
        btnReintentar.setVisible(false);
        btnReintentar.setManaged(false);

        Button btnCopiar = new Button("Copiar enlace");
        btnCopiar.getStyleClass().add("btn-secondary");
        btnCopiar.setOnAction(e -> {
            ClipboardContent contenido = new ClipboardContent();
            contenido.putString(urlFormulario);
            Clipboard.getSystemClipboard().setContent(contenido);
            btnCopiar.setText("Enlace copiado");
        });

        Button btnCerrar = new Button("Cerrar");
        btnCerrar.getStyleClass().add("btn-navy");
        btnCerrar.setOnAction(e -> stage.close());

        HBox barraBotones = new HBox(10, btnReintentar, btnCopiar, btnCerrar);
        barraBotones.setAlignment(Pos.CENTER);

        Runnable cargarQrAsync = () -> {
            btnReintentar.setVisible(false);
            btnReintentar.setManaged(false);
            imgQr.setVisible(false);
            boxCarga.setVisible(true);
            indicadorCarga.setVisible(true);
            lblEstadoQr.setText("Generando código QR con QuickChart...");
            lblEstadoQr.setStyle("");

            qrClient.generarQrPngAsync(urlFormulario).whenComplete((pngBytes, error) -> Platform.runLater(() -> {
                if (!stage.isShowing()) {
                    return;
                }
                if (error != null) {
                    Throwable causa = error.getCause() != null ? error.getCause() : error;
                    indicadorCarga.setVisible(false);
                    lblEstadoQr.setText(causa.getMessage() != null
                            ? causa.getMessage()
                            : "No se pudo obtener el código QR desde QuickChart.");
                    lblEstadoQr.setStyle("-fx-text-fill: #B91C1C; -fx-font-weight: bold;");
                    btnReintentar.setVisible(true);
                    btnReintentar.setManaged(true);
                } else {
                    Image imagen = new Image(new ByteArrayInputStream(pngBytes));
                    imgQr.setImage(imagen);
                    boxCarga.setVisible(false);
                    imgQr.setVisible(true);
                }
            }));
        };

        btnReintentar.setOnAction(e -> cargarQrAsync.run());

        VBox raiz = new VBox(14, lblTitulo, lblHorario, lblCupos, contenedorQr, lblInstruccion, barraBotones);
        raiz.setAlignment(Pos.CENTER);
        raiz.setPadding(new Insets(22, 26, 22, 26));
        raiz.setStyle("-fx-background-color: #F4F7FA;");

        Scene scene = new Scene(raiz);
        URL cssUrl = DialogoQrReserva.class.getResource("/css/estilos.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }
        stage.setScene(scene);

        stage.setOnShown(e -> cargarQrAsync.run());
        stage.showAndWait();
    }
}

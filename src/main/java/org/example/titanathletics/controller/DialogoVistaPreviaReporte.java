package org.example.titanathletics.controller;

import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperPrintManager;
import org.example.titanathletics.report.ResultadoReporte;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

/**
 * Visor modal de JavaFX que muestra la vista previa real de un {@link JasperPrint}
 * generado por JasperReports 7.0.8, con navegación por páginas y control de zoom.
 * Conserva el diseño original del documento (hoja blanca) incluso cuando el modo oscuro está activo.
 */
public final class DialogoVistaPreviaReporte {

    private static final List<Integer> NIVELES_ZOOM = List.of(50, 75, 100, 125, 150, 200);
    private static final int ZOOM_MIN = 50;
    private static final int ZOOM_MAX = 200;
    private static final int PASO_ZOOM = 25;
    private static final float FACTOR_NITIDEZ_MINIMO = 1.5f;

    private DialogoVistaPreviaReporte() {
    }

    public static void mostrar(
            Window owner,
            ResultadoReporte resultado,
            JasperPrint jasperPrint,
            Runnable onExportarPdf
    ) {
        if (jasperPrint == null || jasperPrint.getPages() == null || jasperPrint.getPages().isEmpty()) {
            AlertaUtil.mostrarAdvertencia(
                    "Sin páginas para mostrar",
                    "El reporte generado no contiene páginas para previsualizar."
            );
            return;
        }

        Stage stage = new Stage();
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        } else {
            stage.initModality(Modality.APPLICATION_MODAL);
        }

        String tituloReporte = resultado != null && resultado.getTipo() != null
                ? resultado.getTipo().getTitulo()
                : "Reporte";
        stage.setTitle("Vista previa — " + tituloReporte);
        stage.setMinWidth(780);
        stage.setMinHeight(600);

        int totalPaginas = jasperPrint.getPages().size();
        final int[] paginaActual = {0};
        final int[] zoomPorcentaje = {100};
        final boolean[] actualizandoZoom = {false};

        Button btnPrimera = new Button("Primera");
        btnPrimera.getStyleClass().add("btn-secondary");

        Button btnAnterior = new Button("Anterior");
        btnAnterior.getStyleClass().add("btn-secondary");

        Label lblPagina = new Label();
        lblPagina.getStyleClass().add("field-label");

        Button btnSiguiente = new Button("Siguiente");
        btnSiguiente.getStyleClass().add("btn-secondary");

        Button btnUltima = new Button("Última");
        btnUltima.getStyleClass().add("btn-secondary");

        Button btnZoomMenos = new Button("−");
        btnZoomMenos.getStyleClass().add("btn-secondary");

        ComboBox<Integer> cmbZoom = new ComboBox<>(FXCollections.observableArrayList(NIVELES_ZOOM));
        cmbZoom.setValue(100);
        cmbZoom.setPrefWidth(112);
        cmbZoom.setConverter(new StringConverter<>() {
            @Override
            public String toString(Integer valor) {
                return valor == null ? "100 %" : valor + " %";
            }

            @Override
            public Integer fromString(String s) {
                return 100;
            }
        });

        Button btnZoomMas = new Button("+");
        btnZoomMas.getStyleClass().add("btn-secondary");

        Button btnZoom100 = new Button("100 %");
        btnZoom100.getStyleClass().add("btn-secondary");

        Button btnExportar = new Button("Exportar a PDF");
        btnExportar.getStyleClass().add("btn-navy");
        btnExportar.setVisible(onExportarPdf != null);
        btnExportar.setManaged(onExportarPdf != null);
        btnExportar.setOnAction(e -> {
            if (onExportarPdf != null) {
                onExportarPdf.run();
            }
        });

        Button btnCerrar = new Button("Cerrar");
        btnCerrar.getStyleClass().add("btn-primary");
        btnCerrar.setOnAction(e -> stage.close());

        Region espaciador = new Region();
        HBox.setHgrow(espaciador, Priority.ALWAYS);

        HBox barraHerramientas = new HBox(
                8,
                btnPrimera,
                btnAnterior,
                lblPagina,
                btnSiguiente,
                btnUltima,
                new Separator(javafx.geometry.Orientation.VERTICAL),
                btnZoomMenos,
                cmbZoom,
                btnZoomMas,
                btnZoom100,
                espaciador,
                btnExportar,
                btnCerrar
        );
        barraHerramientas.setAlignment(Pos.CENTER_LEFT);
        barraHerramientas.getStyleClass().add("preview-toolbar");

        ImageView imgPagina = new ImageView();
        imgPagina.setPreserveRatio(true);
        imgPagina.setSmooth(true);

        StackPane hojaDocumento = new StackPane(imgPagina);
        hojaDocumento.getStyleClass().add("preview-page-sheet");
        hojaDocumento.setPadding(new Insets(0));

        StackPane lienzo = new StackPane(hojaDocumento);
        lienzo.setPadding(new Insets(24));
        lienzo.setAlignment(Pos.TOP_CENTER);
        lienzo.getStyleClass().add("preview-canvas");

        ScrollPane scrollPane = new ScrollPane(lienzo);
        scrollPane.setFitToWidth(true);
        scrollPane.setPannable(true);
        scrollPane.getStyleClass().add("preview-canvas");

        Runnable actualizarVista = () -> {
            int idx = paginaActual[0];
            int zoom = zoomPorcentaje[0];
            float escalaVisual = zoom / 100.0f;
            float escalaRender = Math.max(escalaVisual, FACTOR_NITIDEZ_MINIMO);

            try {
                Image imagen = renderizarPagina(jasperPrint, idx, escalaRender);
                imgPagina.setImage(imagen);
                imgPagina.setFitWidth(jasperPrint.getPageWidth() * escalaVisual);
                imgPagina.setFitHeight(jasperPrint.getPageHeight() * escalaVisual);
            } catch (JRException ex) {
                AlertaUtil.mostrarError(
                        "Error en vista previa",
                        "No se pudo renderizar la página " + (idx + 1) + ": " + ex.getMessage()
                );
            }

            lblPagina.setText("Página " + (idx + 1) + " de " + totalPaginas);
            btnPrimera.setDisable(idx <= 0);
            btnAnterior.setDisable(idx <= 0);
            btnSiguiente.setDisable(idx >= totalPaginas - 1);
            btnUltima.setDisable(idx >= totalPaginas - 1);
            btnZoomMenos.setDisable(zoom <= ZOOM_MIN);
            btnZoomMas.setDisable(zoom >= ZOOM_MAX);

            actualizandoZoom[0] = true;
            if (NIVELES_ZOOM.contains(zoom)) {
                cmbZoom.setValue(zoom);
            }
            actualizandoZoom[0] = false;
        };

        btnPrimera.setOnAction(e -> {
            paginaActual[0] = 0;
            scrollPane.setVvalue(0);
            actualizarVista.run();
        });
        btnAnterior.setOnAction(e -> {
            if (paginaActual[0] > 0) {
                paginaActual[0]--;
                scrollPane.setVvalue(0);
                actualizarVista.run();
            }
        });
        btnSiguiente.setOnAction(e -> {
            if (paginaActual[0] < totalPaginas - 1) {
                paginaActual[0]++;
                scrollPane.setVvalue(0);
                actualizarVista.run();
            }
        });
        btnUltima.setOnAction(e -> {
            paginaActual[0] = totalPaginas - 1;
            scrollPane.setVvalue(0);
            actualizarVista.run();
        });

        btnZoomMenos.setOnAction(e -> {
            int nuevo = Math.max(ZOOM_MIN, zoomPorcentaje[0] - PASO_ZOOM);
            if (nuevo != zoomPorcentaje[0]) {
                zoomPorcentaje[0] = nuevo;
                actualizarVista.run();
            }
        });
        btnZoomMas.setOnAction(e -> {
            int nuevo = Math.min(ZOOM_MAX, zoomPorcentaje[0] + PASO_ZOOM);
            if (nuevo != zoomPorcentaje[0]) {
                zoomPorcentaje[0] = nuevo;
                actualizarVista.run();
            }
        });
        btnZoom100.setOnAction(e -> {
            if (zoomPorcentaje[0] != 100) {
                zoomPorcentaje[0] = 100;
                actualizarVista.run();
            }
        });
        cmbZoom.valueProperty().addListener((obs, ant, nuevo) -> {
            if (!actualizandoZoom[0] && nuevo != null && nuevo != zoomPorcentaje[0]) {
                zoomPorcentaje[0] = nuevo;
                actualizarVista.run();
            }
        });

        BorderPane raiz = new BorderPane();
        raiz.setTop(barraHerramientas);
        raiz.setCenter(scrollPane);
        raiz.getStyleClass().add("dialog-surface");

        Scene scene = new Scene(raiz, 1020, 760);
        TemaUtil.aplicarTema(scene);

        scene.setOnKeyPressed(e -> {
            KeyCode code = e.getCode();
            if (code == KeyCode.LEFT || code == KeyCode.PAGE_UP) {
                btnAnterior.fire();
                e.consume();
            } else if (code == KeyCode.RIGHT || code == KeyCode.PAGE_DOWN) {
                btnSiguiente.fire();
                e.consume();
            } else if (code == KeyCode.ADD || code == KeyCode.PLUS) {
                btnZoomMas.fire();
                e.consume();
            } else if (code == KeyCode.SUBTRACT || code == KeyCode.MINUS) {
                btnZoomMenos.fire();
                e.consume();
            } else if (code == KeyCode.ESCAPE) {
                stage.close();
                e.consume();
            }
        });

        actualizarVista.run();

        stage.setScene(scene);
        stage.showAndWait();
    }

    /**
     * Renderiza una página específica de un {@link JasperPrint} usando JasperReports
     * y la convierte directamente a {@link WritableImage} de JavaFX sin dependencias adicionales.
     */
    public static WritableImage renderizarPagina(JasperPrint jasperPrint, int indicePagina, float zoom)
            throws JRException {
        java.awt.Image awtImage = JasperPrintManager.printPageToImage(jasperPrint, indicePagina, zoom);
        BufferedImage buffered = convertirABufferedArgb(awtImage);

        int ancho = buffered.getWidth();
        int alto = buffered.getHeight();
        int[] pixeles = new int[ancho * alto];
        buffered.getRGB(0, 0, ancho, alto, pixeles, 0, ancho);

        WritableImage fxImage = new WritableImage(ancho, alto);
        fxImage.getPixelWriter().setPixels(
                0,
                0,
                ancho,
                alto,
                PixelFormat.getIntArgbInstance(),
                pixeles,
                0,
                ancho
        );
        return fxImage;
    }

    private static BufferedImage convertirABufferedArgb(java.awt.Image img) {
        if (img instanceof BufferedImage bi && bi.getType() == BufferedImage.TYPE_INT_ARGB) {
            return bi;
        }
        int ancho = Math.max(1, img.getWidth(null));
        int alto = Math.max(1, img.getHeight(null));
        BufferedImage argb = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = argb.createGraphics();
        try {
            g.drawImage(img, 0, 0, null);
        } finally {
            g.dispose();
        }
        return argb;
    }
}

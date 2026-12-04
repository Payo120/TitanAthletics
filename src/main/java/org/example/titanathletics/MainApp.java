package org.example.titanathletics;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.example.titanathletics.controller.TemaUtil;
import org.example.titanathletics.database.JPAUtil;

import java.net.URL;

/**
 * Clase principal de la aplicación de escritorio Titan Athletics.
 */
public class MainApp extends Application {

    @Override
    public void start(Stage stage) throws Exception {
        URL fxmlUrl = MainApp.class.getResource("/views/main-view.fxml");
        if (fxmlUrl == null) {
            throw new IllegalStateException("No se encontró la vista principal /views/main-view.fxml");
        }

        FXMLLoader loader = new FXMLLoader(fxmlUrl);
        Parent root = loader.load();

        Scene scene = new Scene(root, 1340, 770);
        URL cssUrl = MainApp.class.getResource("/css/estilos.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }
        TemaUtil.aplicarTema(scene);

        stage.setTitle("Titan Athletics — Gestión de Membresías, Clases y Asistencia");
        stage.setMinWidth(1120);
        stage.setMinHeight(680);
        stage.setScene(scene);
        stage.show();
    }

    @Override
    public void stop() {
        // Cierra la fábrica de JPA al salir de la aplicación para liberar conexiones con PostgreSQL.
        JPAUtil.cerrar();
    }

    public static void main(String[] args) {
        launch(args);
    }
}

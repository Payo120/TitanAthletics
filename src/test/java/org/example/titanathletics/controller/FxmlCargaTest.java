package org.example.titanathletics.controller;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import org.example.titanathletics.database.JPAUtil;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Comprueba en un entorno con pantalla gráfica y PostgreSQL de prueba que las siete vistas FXML
 * cargan sin errores de fx:id, fx:controller ni manejadores onAction.
 */
class FxmlCargaTest {

    private static boolean toolkitIniciado;

    @BeforeAll
    static void iniciarJavaFxSiDisponible() {
        String url = obtenerProp("DB_URL");
        String user = obtenerProp("DB_USER");
        String password = obtenerProp("DB_PASSWORD");
        Assumptions.assumeTrue(
                url != null && user != null && password != null && url.contains("test"),
                "Prueba de carga FXML omitida: configure DB_URL (base de prueba), DB_USER y DB_PASSWORD."
        );

        try {
            CompletableFuture<Void> listo = new CompletableFuture<>();
            Platform.startup(() -> listo.complete(null));
            listo.get(10, TimeUnit.SECONDS);
            toolkitIniciado = true;
        } catch (IllegalStateException yaIniciado) {
            toolkitIniciado = true;
        } catch (Throwable sinPantalla) {
            Assumptions.assumeTrue(false, "Entorno sin pantalla gráfica JavaFX: " + sinPantalla.getMessage());
        }
    }

    @AfterAll
    static void limpiar() {
        JPAUtil.cerrar();
    }

    @Test
    void cargarTodasLasVistasFxmlSinErrores() throws Exception {
        Assumptions.assumeTrue(toolkitIniciado);

        List<String> vistas = List.of(
                "/views/main-view.fxml",
                "/views/planes-view.fxml",
                "/views/miembros-view.fxml",
                "/views/clases-view.fxml",
                "/views/reservas-view.fxml",
                "/views/asistencia-view.fxml",
                "/views/reportes-view.fxml"
        );

        for (String ruta : vistas) {
            CompletableFuture<Parent> futuro = new CompletableFuture<>();
            Platform.runLater(() -> {
                try {
                    URL url = FxmlCargaTest.class.getResource(ruta);
                    assertNotNull(url, "No se encontró el recurso FXML: " + ruta);
                    FXMLLoader loader = new FXMLLoader(url);
                    Parent root = loader.load();
                    assertNotNull(loader.getController(), "El controlador debe estar vinculado en " + ruta);
                    futuro.complete(root);
                } catch (Throwable ex) {
                    futuro.completeExceptionally(ex);
                }
            });
            Parent nodo = futuro.get(15, TimeUnit.SECONDS);
            assertNotNull(nodo, "La vista FXML debe construirse correctamente: " + ruta);
        }
    }

    private static String obtenerProp(String clave) {
        String sys = System.getProperty(clave);
        if (sys != null && !sys.isBlank()) {
            return sys;
        }
        String env = System.getenv(clave);
        return (env != null && !env.isBlank()) ? env : null;
    }
}

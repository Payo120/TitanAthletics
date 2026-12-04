package org.example.titanathletics.controller;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.example.titanathletics.database.JPAUtil;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void planesSinAsteriscosYCambioDeTemaConservaFormularioYPersistePreferencia() throws Exception {
        Assumptions.assumeTrue(toolkitIniciado);

        CompletableFuture<Void> futuro = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                // 1. Verificar Planes sin '*' en sus etiquetas
                FXMLLoader loaderPlanes = new FXMLLoader(FxmlCargaTest.class.getResource("/views/planes-view.fxml"));
                Parent rootPlanes = loaderPlanes.load();
                Set<Node> etiquetas = rootPlanes.lookupAll(".field-label");
                assertFalse(etiquetas.isEmpty(), "Debe haber etiquetas de campo en Planes");
                for (Node n : etiquetas) {
                    if (n instanceof Label lbl) {
                        assertFalse(lbl.getText().contains("*"),
                                "Las etiquetas de Planes no deben contener '*': " + lbl.getText());
                    }
                }

                // 2. Verificar que alternar tema conserva datos a medio llenar en el formulario
                Scene scenePlanes = new Scene(rootPlanes);
                TextField txtNombre = (TextField) rootPlanes.lookup("#txtNombre");
                TextField txtDuracion = (TextField) rootPlanes.lookup("#txtDuracion");
                assertNotNull(txtNombre);
                assertNotNull(txtDuracion);
                txtNombre.setText("Plan Demo Nocturno");
                txtDuracion.setText("45");

                TemaUtil.aplicarTema(scenePlanes, true);
                assertTrue(rootPlanes.getStyleClass().contains(TemaUtil.CLASE_MODO_OSCURO));
                assertEquals("Plan Demo Nocturno", txtNombre.getText());
                assertEquals("45", txtDuracion.getText());

                TemaUtil.aplicarTema(scenePlanes, false);
                assertFalse(rootPlanes.getStyleClass().contains(TemaUtil.CLASE_MODO_OSCURO));
                assertEquals("Plan Demo Nocturno", txtNombre.getText());
                assertEquals("45", txtDuracion.getText());

                // 3. Verificar control visible de tema en main-view y botón Vista previa en reportes-view
                FXMLLoader loaderMain = new FXMLLoader(FxmlCargaTest.class.getResource("/views/main-view.fxml"));
                Parent rootMain = loaderMain.load();
                ToggleButton btnTema = (ToggleButton) rootMain.lookup("#btnTema");
                assertNotNull(btnTema, "main-view.fxml debe tener el control visible #btnTema");

                FXMLLoader loaderRep = new FXMLLoader(FxmlCargaTest.class.getResource("/views/reportes-view.fxml"));
                Parent rootRep = loaderRep.load();
                Button btnVistaPrevia = (Button) rootRep.lookup("#btnVistaPrevia");
                assertNotNull(btnVistaPrevia, "reportes-view.fxml debe tener el botón #btnVistaPrevia");
                assertEquals("Vista previa", btnVistaPrevia.getText());

                futuro.complete(null);
            } catch (Throwable ex) {
                futuro.completeExceptionally(ex);
            }
        });
        futuro.get(15, TimeUnit.SECONDS);

        // 4. Verificar persistencia de preferencia con java.util.prefs.Preferences en un nodo temporal aislado
        Preferences prefsPrueba = Preferences.userRoot().node("/titanathletics/test-tema-" + System.nanoTime());
        try {
            assertFalse(TemaUtil.esModoOscuro(prefsPrueba));
            TemaUtil.establecerModoOscuro(prefsPrueba, true);
            assertTrue(TemaUtil.esModoOscuro(prefsPrueba));
            TemaUtil.establecerModoOscuro(prefsPrueba, false);
            assertFalse(TemaUtil.esModoOscuro(prefsPrueba));
        } finally {
            prefsPrueba.removeNode();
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

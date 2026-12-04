package org.example.titanathletics.controller;

import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import org.example.titanathletics.MainApp;

import java.net.URL;
import java.util.prefs.Preferences;

/**
 * Gestiona el tema visual (claro u oscuro) de Titan Athletics, aplicándolo de forma inmediata
 * mediante clases CSS sin recargar vistas y persistiendo la preferencia con {@link Preferences}.
 */
public final class TemaUtil {

    public static final String CLASE_MODO_OSCURO = "dark-theme";
    public static final String CLAVE_PREFERENCIA_TEMA = "ui.tema.oscuro";
    private static final String RUTA_CSS = "/css/estilos.css";

    private static final Preferences PREFS_DEFECTO = Preferences.userNodeForPackage(MainApp.class);

    private TemaUtil() {
    }

    public static boolean esModoOscuro() {
        return esModoOscuro(PREFS_DEFECTO);
    }

    static boolean esModoOscuro(Preferences prefs) {
        return prefs.getBoolean(CLAVE_PREFERENCIA_TEMA, false);
    }

    public static void establecerModoOscuro(boolean oscuro) {
        establecerModoOscuro(PREFS_DEFECTO, oscuro);
    }

    static void establecerModoOscuro(Preferences prefs, boolean oscuro) {
        prefs.putBoolean(CLAVE_PREFERENCIA_TEMA, oscuro);
    }

    /**
     * Alterna el tema guardado y lo aplica inmediatamente a la escena recibida.
     */
    public static boolean alternar(Scene scene) {
        boolean nuevoEstado = !esModoOscuro();
        establecerModoOscuro(nuevoEstado);
        aplicarTema(scene, nuevoEstado);
        return nuevoEstado;
    }

    /**
     * Aplica el tema guardado a una escena JavaFX (asegurando que la hoja de estilos esté cargada).
     */
    public static void aplicarTema(Scene scene) {
        aplicarTema(scene, esModoOscuro());
    }

    public static void aplicarTema(Scene scene, boolean oscuro) {
        if (scene == null) {
            return;
        }
        asegurarHojaEstilos(scene.getStylesheets());
        aplicarClaseTema(scene.getRoot(), oscuro);
    }

    /**
     * Aplica el tema guardado al {@link DialogPane} de alertas y diálogos estándar de JavaFX.
     */
    public static void aplicarTema(DialogPane dialogPane) {
        if (dialogPane == null) {
            return;
        }
        asegurarHojaEstilos(dialogPane.getStylesheets());
        aplicarClaseTema(dialogPane, esModoOscuro());
    }

    public static void aplicarClaseTema(Parent nodo, boolean oscuro) {
        if (nodo == null) {
            return;
        }
        if (oscuro) {
            if (!nodo.getStyleClass().contains(CLASE_MODO_OSCURO)) {
                nodo.getStyleClass().add(CLASE_MODO_OSCURO);
            }
        } else {
            nodo.getStyleClass().remove(CLASE_MODO_OSCURO);
        }
    }

    private static void asegurarHojaEstilos(javafx.collections.ObservableList<String> stylesheets) {
        URL cssUrl = TemaUtil.class.getResource(RUTA_CSS);
        if (cssUrl == null) {
            return;
        }
        String externa = cssUrl.toExternalForm();
        if (!stylesheets.contains(externa)) {
            stylesheets.add(externa);
        }
    }
}

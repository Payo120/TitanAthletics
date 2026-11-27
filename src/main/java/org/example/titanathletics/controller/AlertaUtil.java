package org.example.titanathletics.controller;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

import java.util.Optional;

/**
 * Utilidad sencilla para mostrar mensajes claros de información, advertencia, error y confirmación.
 */
public final class AlertaUtil {

    private AlertaUtil() {
    }

    public static void mostrarInfo(String titulo, String mensaje) {
        Alert alerta = new Alert(Alert.AlertType.INFORMATION);
        alerta.setTitle(titulo);
        alerta.setHeaderText(null);
        alerta.setContentText(mensaje);
        alerta.showAndWait();
    }

    public static void mostrarAdvertencia(String titulo, String mensaje) {
        Alert alerta = new Alert(Alert.AlertType.WARNING);
        alerta.setTitle(titulo);
        alerta.setHeaderText(null);
        alerta.setContentText(mensaje);
        alerta.showAndWait();
    }

    public static void mostrarError(String titulo, String mensaje) {
        Alert alerta = new Alert(Alert.AlertType.ERROR);
        alerta.setTitle(titulo);
        alerta.setHeaderText(null);
        alerta.setContentText(mensaje);
        alerta.showAndWait();
    }

    public static boolean confirmar(String titulo, String mensaje) {
        Alert alerta = new Alert(Alert.AlertType.CONFIRMATION);
        alerta.setTitle(titulo);
        alerta.setHeaderText(null);
        alerta.setContentText(mensaje);
        Optional<ButtonType> respuesta = alerta.showAndWait();
        return respuesta.isPresent() && respuesta.get() == ButtonType.OK;
    }

    /**
     * Extrae un mensaje comprensible cuando ocurre un fallo de conexión o persistencia.
     */
    public static String resumirErrorConexion(Throwable ex) {
        StringBuilder sb = new StringBuilder();
        Throwable actual = ex;
        while (actual != null) {
            if (actual.getMessage() != null) {
                sb.append(actual.getMessage()).append(" ");
            }
            actual = actual.getCause();
        }
        String detalle = sb.toString().toLowerCase();
        if (detalle.contains("connection") || detalle.contains("password") || detalle.contains("authentication")
                || detalle.contains("does not exist")) {
            return "No fue posible conectar con PostgreSQL.\n\n"
                    + "Verifique que el servicio de PostgreSQL esté activo, que la base 'titan_athletics' exista "
                    + "y que las variables de entorno DB_URL, DB_USER y DB_PASSWORD estén configuradas.";
        }
        return ex.getMessage() != null ? ex.getMessage() : "Ocurrió un error inesperado.";
    }
}

package org.example.titanathletics.integracion;

/**
 * Representa un fallo temporal o de comunicación/autorización al consultar Google Forms API.
 * Estos errores no marcan respuestas como procesadas y permiten reintentar más tarde.
 */
public class ErrorConexionGoogleFormsException extends RuntimeException {

    public ErrorConexionGoogleFormsException(String message) {
        super(message);
    }

    public ErrorConexionGoogleFormsException(String message, Throwable cause) {
        super(message, cause);
    }
}

package org.example.titanathletics.integracion;

import java.util.List;

/**
 * Contrato de lectura de respuestas del formulario de reservas.
 * En producción se implementa contra Google Forms API ({@link GoogleFormsApiClient});
 * en pruebas permite inyectar respuestas simuladas o fallos temporales de red.
 */
@FunctionalInterface
public interface FuenteRespuestasFormulario {

    List<RespuestaFormularioQr> listarRespuestas(String formId);
}

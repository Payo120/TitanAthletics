package org.example.titanathletics.report;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Instantánea inmutable de los resultados y filtros mostrados en pantalla.
 * Garantiza que el PDF exportado coincida exactamente con la tabla consultada por el usuario.
 */
public class ResultadoReporte {

    private final TipoReporte tipo;
    private final List<?> filas;
    private final Map<String, Object> parametros;
    private final String resumenPantalla;

    public ResultadoReporte(
            TipoReporte tipo,
            List<?> filas,
            Map<String, Object> parametros,
            String resumenPantalla
    ) {
        this.tipo = tipo;
        this.filas = List.copyOf(filas);
        this.parametros = Collections.unmodifiableMap(new HashMap<>(parametros));
        this.resumenPantalla = resumenPantalla;
    }

    public TipoReporte getTipo() {
        return tipo;
    }

    public List<?> getFilas() {
        return filas;
    }

    public Map<String, Object> getParametros() {
        return new HashMap<>(parametros);
    }

    public String getResumenPantalla() {
        return resumenPantalla;
    }
}

package org.example.titanathletics.service;

import java.util.Collections;
import java.util.List;

/**
 * Resumen inmutable del resultado de sincronizar solicitudes de Google Forms contra PostgreSQL.
 */
public class ResultadoSincronizacionQr {

    private final int confirmadas;
    private final int miembrosCreados;
    private final int rechazadas;
    private final int omitidasYaProcesadas;
    private final List<String> detallesConfirmadas;
    private final List<String> detallesRechazadas;
    private final String errorTemporal;
    private final boolean omitidaPorConcurrencia;

    public ResultadoSincronizacionQr(
            int confirmadas,
            int rechazadas,
            int omitidasYaProcesadas,
            List<String> detallesConfirmadas,
            List<String> detallesRechazadas,
            String errorTemporal,
            boolean omitidaPorConcurrencia
    ) {
        this(confirmadas, 0, rechazadas, omitidasYaProcesadas,
                detallesConfirmadas, detallesRechazadas, errorTemporal, omitidaPorConcurrencia);
    }

    public ResultadoSincronizacionQr(
            int confirmadas,
            int miembrosCreados,
            int rechazadas,
            int omitidasYaProcesadas,
            List<String> detallesConfirmadas,
            List<String> detallesRechazadas,
            String errorTemporal,
            boolean omitidaPorConcurrencia
    ) {
        this.confirmadas = confirmadas;
        this.miembrosCreados = miembrosCreados;
        this.rechazadas = rechazadas;
        this.omitidasYaProcesadas = omitidasYaProcesadas;
        this.detallesConfirmadas = detallesConfirmadas != null
                ? Collections.unmodifiableList(detallesConfirmadas)
                : List.of();
        this.detallesRechazadas = detallesRechazadas != null
                ? Collections.unmodifiableList(detallesRechazadas)
                : List.of();
        this.errorTemporal = errorTemporal;
        this.omitidaPorConcurrencia = omitidaPorConcurrencia;
    }

    public static ResultadoSincronizacionQr conErrorTemporal(String mensaje) {
        return new ResultadoSincronizacionQr(0, 0, 0, 0, List.of(), List.of(), mensaje, false);
    }

    public static ResultadoSincronizacionQr yaEnCurso() {
        return new ResultadoSincronizacionQr(0, 0, 0, 0, List.of(), List.of(), null, true);
    }

    public int getConfirmadas() {
        return confirmadas;
    }

    public int getMiembrosCreados() {
        return miembrosCreados;
    }

    public int getRechazadas() {
        return rechazadas;
    }

    public int getOmitidasYaProcesadas() {
        return omitidasYaProcesadas;
    }

    public List<String> getDetallesConfirmadas() {
        return detallesConfirmadas;
    }

    public List<String> getDetallesRechazadas() {
        return detallesRechazadas;
    }

    public String getErrorTemporal() {
        return errorTemporal;
    }

    public boolean huboErrorTemporal() {
        return errorTemporal != null && !errorTemporal.isBlank();
    }

    public boolean isOmitidaPorConcurrencia() {
        return omitidaPorConcurrencia;
    }

    public boolean huboCambiosORechazos() {
        return confirmadas > 0 || rechazadas > 0;
    }

    /**
     * Genera un mensaje breve y claro para recepción (por ejemplo, "1 reserva confirmada",
     * "1 nuevo miembro registrado y 1 reserva confirmada" o "Solicitud rechazada: ...").
     */
    public String construirResumenBreve() {
        if (omitidaPorConcurrencia) {
            return "Ya hay una sincronización en curso.";
        }
        if (huboErrorTemporal()) {
            return "No se pudo consultar Google Forms (" + errorTemporal + "). Se muestran los datos locales; puede reintentar.";
        }
        if (confirmadas == 0 && rechazadas == 0) {
            return "Sin solicitudes nuevas.";
        }
        String textoMiembros = miembrosCreados == 1
                ? "1 nuevo miembro registrado y "
                : (miembrosCreados > 1 ? miembrosCreados + " nuevos miembros registrados y " : "");

        if (confirmadas > 0 && rechazadas == 0) {
            String textoConf = confirmadas == 1 ? "1 reserva confirmada" : confirmadas + " reservas confirmadas";
            return textoMiembros + textoConf + ".";
        }
        if (confirmadas == 0 && rechazadas == 1) {
            String motivo = !detallesRechazadas.isEmpty() ? detallesRechazadas.get(0) : "no cumplió las reglas.";
            return "Solicitud rechazada: " + motivo;
        }
        if (confirmadas == 0) {
            return rechazadas + " solicitudes rechazadas.";
        }
        String textoConf = confirmadas == 1 ? "1 reserva confirmada" : confirmadas + " reservas confirmadas";
        String textoRech = rechazadas == 1 ? "1 solicitud rechazada" : rechazadas + " solicitudes rechazadas";
        return textoMiembros + textoConf + " · " + textoRech + ".";
    }
}

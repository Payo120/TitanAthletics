package org.example.titanathletics.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import org.example.titanathletics.dao.MiembroDAO;
import org.example.titanathletics.dao.SolicitudReservaQrDAO;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.integracion.ErrorConexionGoogleFormsException;
import org.example.titanathletics.integracion.FuenteRespuestasFormulario;
import org.example.titanathletics.integracion.RespuestaFormularioQr;
import org.example.titanathletics.model.Miembro;
import org.example.titanathletics.model.Reserva;
import org.example.titanathletics.model.ResultadoSolicitudQr;
import org.example.titanathletics.model.SolicitudReservaQr;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Procesa las solicitudes enviadas desde Google Forms (QR) hacia reservas reales en PostgreSQL:
 * - Ordena las solicitudes por orden de envío (createTime / lastSubmittedTime).
 * - Identifica un único miembro por correo verificado (respondentEmail) y valida la clase en PostgreSQL.
 * - Reutiliza {@link ReservaService#confirmarReservaEnTransaccion} dentro de la misma transacción
 *   en que guarda {@link SolicitudReservaQr} con restricción única (form_id, response_id).
 * - Distingue rechazos definitivos (persistidos para no reprocesarlos) de fallos temporales (reintentables).
 */
public class SincronizacionReservasQrService {

    private static final Comparator<RespuestaFormularioQr> ORDEN_ENVIO = Comparator
            .comparing(
                    RespuestaFormularioQr::instanteEnvio,
                    Comparator.nullsLast(Instant::compareTo)
            )
            .thenComparing(
                    r -> r.responseId() != null ? r.responseId() : "",
                    String::compareTo
            );

    private final AtomicBoolean sincronizando = new AtomicBoolean(false);
    private final ReservaService reservaService;
    private final MiembroDAO miembroDAO;
    private final SolicitudReservaQrDAO solicitudDAO;

    public SincronizacionReservasQrService() {
        this(new ReservaService(), new MiembroDAO(), new SolicitudReservaQrDAO());
    }

    public SincronizacionReservasQrService(
            ReservaService reservaService,
            MiembroDAO miembroDAO,
            SolicitudReservaQrDAO solicitudDAO
    ) {
        this.reservaService = reservaService;
        this.miembroDAO = miembroDAO;
        this.solicitudDAO = solicitudDAO;
    }

    public boolean estaSincronizando() {
        return sincronizando.get();
    }

    public ResultadoSincronizacionQr sincronizar(String formId, FuenteRespuestasFormulario fuente) {
        return sincronizar(formId, fuente, LocalDateTime.now());
    }

    public ResultadoSincronizacionQr sincronizar(
            String formId,
            FuenteRespuestasFormulario fuente,
            LocalDateTime ahora
    ) {
        if (!sincronizando.compareAndSet(false, true)) {
            return ResultadoSincronizacionQr.yaEnCurso();
        }
        try {
            List<RespuestaFormularioQr> respuestas;
            try {
                respuestas = fuente.listarRespuestas(formId);
            } catch (ErrorConexionGoogleFormsException ex) {
                return ResultadoSincronizacionQr.conErrorTemporal(ex.getMessage());
            }

            if (respuestas == null || respuestas.isEmpty()) {
                return new ResultadoSincronizacionQr(0, 0, 0, List.of(), List.of(), null, false);
            }

            List<RespuestaFormularioQr> ordenadas = respuestas.stream()
                    .filter(r -> r != null && r.responseId() != null && !r.responseId().isBlank())
                    .sorted(ORDEN_ENVIO)
                    .toList();

            int confirmadas = 0;
            int rechazadas = 0;
            int omitidas = 0;
            List<String> detallesConfirmadas = new ArrayList<>();
            List<String> detallesRechazadas = new ArrayList<>();

            for (RespuestaFormularioQr solicitud : ordenadas) {
                ResultadoUnitario resultado = procesarRespuestaIndividual(formId.trim(), solicitud, ahora);
                switch (resultado.tipo()) {
                    case CONFIRMADA -> {
                        confirmadas++;
                        detallesConfirmadas.add(resultado.mensaje());
                    }
                    case RECHAZADA -> {
                        rechazadas++;
                        detallesRechazadas.add(resultado.mensaje());
                    }
                    case OMITIDA -> omitidas++;
                    case ERROR_TEMPORAL -> {
                        return new ResultadoSincronizacionQr(
                                confirmadas,
                                rechazadas,
                                omitidas,
                                detallesConfirmadas,
                                detallesRechazadas,
                                resultado.mensaje(),
                                false
                        );
                    }
                }
            }

            return new ResultadoSincronizacionQr(
                    confirmadas,
                    rechazadas,
                    omitidas,
                    detallesConfirmadas,
                    detallesRechazadas,
                    null,
                    false
            );
        } finally {
            sincronizando.set(false);
        }
    }

    private ResultadoUnitario procesarRespuestaIndividual(
            String formId,
            RespuestaFormularioQr respuesta,
            LocalDateTime ahora
    ) {
        String responseId = respuesta.responseId().trim();
        String correo = respuesta.correoVerificado() != null ? respuesta.correoVerificado().trim() : null;
        Long claseId = parsearClaseIdPositivo(respuesta.claseIdTexto());
        Miembro miembroResuelto = null;

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();

            if (solicitudDAO.existePorFormularioYRespuesta(em, formId, responseId)) {
                tx.commit();
                return new ResultadoUnitario(TipoUnitario.OMITIDA, null);
            }

            if (correo == null || correo.isBlank()) {
                throw new ReglaNegocioException("La solicitud no incluye correo verificado de Google.");
            }

            List<Miembro> coincidencias = miembroDAO.buscarPorCorreoExacto(em, correo);
            if (coincidencias.isEmpty()) {
                throw new ReglaNegocioException("No existe un miembro registrado con el correo " + correo + ".");
            }
            if (coincidencias.size() > 1) {
                throw new ReglaNegocioException(
                        "El correo " + correo + " coincide con varios miembros (" + coincidencias.size() + "). Corrija el duplicado en Miembros."
                );
            }
            miembroResuelto = coincidencias.get(0);

            if (claseId == null) {
                throw new ReglaNegocioException("El identificador de clase enviado en el formulario no es válido.");
            }

            // Reutiliza exactamente las mismas validaciones y el bloqueo pesimista de ReservaService
            // dentro de esta misma transacción compartida.
            Reserva reservaConfirmada = reservaService.confirmarReservaEnTransaccion(
                    em,
                    miembroResuelto.getId(),
                    claseId,
                    ahora
            );
            em.flush();

            String descripcionConfirmada = miembroResuelto.getNombreCompleto()
                    + " -> " + reservaConfirmada.getClase().getActividad()
                    + " (" + reservaConfirmada.getClase().getFechaFormateada()
                    + " " + reservaConfirmada.getClase().getHoraFormateada() + ")";

            SolicitudReservaQr registro = crearRegistro(
                    formId,
                    responseId,
                    correo,
                    claseId,
                    miembroResuelto,
                    reservaConfirmada,
                    respuesta.getFechaEnvioLocal(),
                    ahora,
                    ResultadoSolicitudQr.CONFIRMADA,
                    "Reserva confirmada: " + descripcionConfirmada
            );
            em.persist(registro);

            tx.commit();
            return new ResultadoUnitario(TipoUnitario.CONFIRMADA, descripcionConfirmada);
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            em.close();
            em = null;
            try {
                boolean registrada = registrarRechazoDefinitivo(
                        formId,
                        responseId,
                        correo,
                        claseId,
                        miembroResuelto != null ? miembroResuelto.getId() : null,
                        respuesta.getFechaEnvioLocal(),
                        ahora,
                        ex.getMessage()
                );
                if (!registrada) {
                    return new ResultadoUnitario(TipoUnitario.OMITIDA, null);
                }
            } catch (RuntimeException dbEx) {
                return new ResultadoUnitario(
                        TipoUnitario.ERROR_TEMPORAL,
                        "Error temporal de base de datos al registrar el rechazo: " + dbEx.getMessage()
                );
            }
            String prefijo = correo != null && !correo.isBlank() ? correo + ": " : "";
            return new ResultadoUnitario(TipoUnitario.RECHAZADA, prefijo + ex.getMessage());
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            if (esViolacionUnicaSolicitud(ex)) {
                return new ResultadoUnitario(TipoUnitario.OMITIDA, null);
            }
            return new ResultadoUnitario(
                    TipoUnitario.ERROR_TEMPORAL,
                    "Error temporal de base de datos al procesar solicitudes: " + ex.getMessage()
            );
        } finally {
            if (em != null && em.isOpen()) {
                em.close();
            }
        }
    }

    private boolean registrarRechazoDefinitivo(
            String formId,
            String responseId,
            String correo,
            Long claseId,
            Long miembroId,
            LocalDateTime fechaEnvio,
            LocalDateTime ahora,
            String motivo
    ) {
        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            if (solicitudDAO.existePorFormularioYRespuesta(em, formId, responseId)) {
                tx.commit();
                return false;
            }
            Miembro miembroRef = miembroId != null ? em.find(Miembro.class, miembroId) : null;
            SolicitudReservaQr rechazo = crearRegistro(
                    formId,
                    responseId,
                    correo,
                    claseId,
                    miembroRef,
                    null,
                    fechaEnvio,
                    ahora,
                    ResultadoSolicitudQr.RECHAZADA,
                    motivo
            );
            em.persist(rechazo);
            tx.commit();
            return true;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            if (esViolacionUnicaSolicitud(ex)) {
                return false;
            }
            throw ex;
        } finally {
            em.close();
        }
    }

    private static SolicitudReservaQr crearRegistro(
            String formId,
            String responseId,
            String correo,
            Long claseId,
            Miembro miembro,
            Reserva reserva,
            LocalDateTime fechaEnvio,
            LocalDateTime fechaProcesamiento,
            ResultadoSolicitudQr resultado,
            String detalle
    ) {
        SolicitudReservaQr s = new SolicitudReservaQr();
        s.setFormId(recortar(formId, 120));
        s.setResponseId(recortar(responseId, 120));
        s.setCorreoSolicitante(recortar(correo, 120));
        s.setClaseIdSolicitada(claseId);
        s.setMiembro(miembro);
        s.setReserva(reserva);
        s.setFechaEnvio(fechaEnvio);
        s.setFechaProcesamiento(fechaProcesamiento);
        s.setResultado(resultado);
        s.setDetalle(recortar(detalle, 300));
        return s;
    }

    private static Long parsearClaseIdPositivo(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            long id = Long.parseLong(texto.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean esViolacionUnicaSolicitud(Throwable ex) {
        Throwable actual = ex;
        while (actual != null) {
            String msg = actual.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase();
                if (lower.contains("uq_solicitud_qr_form_response")
                        || (lower.contains("23505") && lower.contains("solicitud_reserva_qr"))) {
                    return true;
                }
            }
            actual = actual.getCause();
        }
        return false;
    }

    private static String recortar(String texto, int max) {
        if (texto == null) {
            return null;
        }
        String limpio = texto.trim();
        return limpio.length() <= max ? limpio : limpio.substring(0, max);
    }

    private enum TipoUnitario {
        CONFIRMADA,
        RECHAZADA,
        OMITIDA,
        ERROR_TEMPORAL
    }

    private record ResultadoUnitario(TipoUnitario tipo, String mensaje) {
    }
}

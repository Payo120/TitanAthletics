package org.example.titanathletics.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import org.example.titanathletics.dao.MiembroDAO;
import org.example.titanathletics.dao.PlanMembresiaDAO;
import org.example.titanathletics.dao.SolicitudReservaQrDAO;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.integracion.ErrorConexionGoogleFormsException;
import org.example.titanathletics.integracion.FuenteRespuestasFormulario;
import org.example.titanathletics.integracion.RespuestaFormularioQr;
import org.example.titanathletics.model.Miembro;
import org.example.titanathletics.model.PlanMembresia;
import org.example.titanathletics.model.Reserva;
import org.example.titanathletics.model.ResultadoSolicitudQr;
import org.example.titanathletics.model.SolicitudReservaQr;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Procesa las solicitudes enviadas desde Google Forms (QR) hacia reservas reales en PostgreSQL:
 * - Ordena las solicitudes por orden de envío (createTime / lastSubmittedTime).
 * - Identifica al miembro por correo verificado (respondentEmail); si aún no está registrado y el envío
 *   incluye Nombre completo, Documento único y Plan de membresía válido, da de alta el miembro nuevo
 *   y confirma su reserva dentro de la misma transacción JPA.
 * - Reutiliza {@link ReservaService#confirmarReservaEnTransaccion} junto al registro único en
 *   {@link SolicitudReservaQr} (form_id, response_id).
 * - Distingue rechazos definitivos (persistidos tras rollback completo) de fallos temporales (reintentables).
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
    private final PlanMembresiaDAO planDAO;
    private final SolicitudReservaQrDAO solicitudDAO;

    public SincronizacionReservasQrService() {
        this(new ReservaService(), new MiembroDAO(), new PlanMembresiaDAO(), new SolicitudReservaQrDAO());
    }

    public SincronizacionReservasQrService(
            ReservaService reservaService,
            MiembroDAO miembroDAO,
            SolicitudReservaQrDAO solicitudDAO
    ) {
        this(reservaService, miembroDAO, new PlanMembresiaDAO(), solicitudDAO);
    }

    public SincronizacionReservasQrService(
            ReservaService reservaService,
            MiembroDAO miembroDAO,
            PlanMembresiaDAO planDAO,
            SolicitudReservaQrDAO solicitudDAO
    ) {
        this.reservaService = reservaService;
        this.miembroDAO = miembroDAO;
        this.planDAO = planDAO;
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
                return new ResultadoSincronizacionQr(0, 0, 0, 0, List.of(), List.of(), null, false);
            }

            List<RespuestaFormularioQr> ordenadas = respuestas.stream()
                    .filter(r -> r != null && r.responseId() != null && !r.responseId().isBlank())
                    .sorted(ORDEN_ENVIO)
                    .toList();

            int confirmadas = 0;
            int miembrosCreados = 0;
            int rechazadas = 0;
            int omitidas = 0;
            List<String> detallesConfirmadas = new ArrayList<>();
            List<String> detallesRechazadas = new ArrayList<>();

            for (RespuestaFormularioQr solicitud : ordenadas) {
                ResultadoUnitario resultado = procesarRespuestaIndividual(formId.trim(), solicitud, ahora);
                switch (resultado.tipo()) {
                    case CONFIRMADA -> {
                        confirmadas++;
                        if (resultado.nuevoMiembroCreado()) {
                            miembrosCreados++;
                        }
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
                                miembrosCreados,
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
                    miembrosCreados,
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
        Long claseId = resolverClaseId(respuesta.claseIdTexto(), respuesta.claseOpcionTexto());
        Miembro miembroExistente = null;
        boolean nuevoMiembroCreado = false;

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();

            if (solicitudDAO.existePorFormularioYRespuesta(em, formId, responseId)) {
                tx.commit();
                return new ResultadoUnitario(TipoUnitario.OMITIDA, false, null);
            }

            if (correo == null || correo.isBlank()) {
                throw new ReglaNegocioException("La solicitud no incluye correo verificado de Google.");
            }

            List<Miembro> coincidencias = miembroDAO.buscarPorCorreoExacto(em, correo);
            if (coincidencias.size() > 1) {
                throw new ReglaNegocioException(
                        "El correo " + correo + " coincide con varios miembros (" + coincidencias.size() + "). Corrija el duplicado en Miembros."
                );
            }

            Miembro miembroObjetivo;
            if (coincidencias.size() == 1) {
                miembroExistente = coincidencias.get(0);
                miembroObjetivo = miembroExistente;
            } else {
                miembroObjetivo = crearNuevoMiembroEnTransaccion(em, correo, respuesta, ahora.toLocalDate());
                nuevoMiembroCreado = true;
            }

            if (claseId == null) {
                throw new ReglaNegocioException("El identificador de clase enviado en el formulario no es válido.");
            }

            // Reutiliza exactamente las mismas validaciones y el bloqueo pesimista de ReservaService
            // dentro de esta misma transacción compartida.
            Reserva reservaConfirmada = reservaService.confirmarReservaEnTransaccion(
                    em,
                    miembroObjetivo.getId(),
                    claseId,
                    ahora
            );
            em.flush();

            String etiquetaNuevo = nuevoMiembroCreado ? " [Nuevo miembro]" : "";
            String descripcionConfirmada = miembroObjetivo.getNombreCompleto()
                    + etiquetaNuevo
                    + " -> " + reservaConfirmada.getClase().getActividad()
                    + " (" + reservaConfirmada.getClase().getFechaFormateada()
                    + " " + reservaConfirmada.getClase().getHoraFormateada() + ")";

            SolicitudReservaQr registro = crearRegistro(
                    formId,
                    responseId,
                    correo,
                    claseId,
                    miembroObjetivo,
                    reservaConfirmada,
                    respuesta.getFechaEnvioLocal(),
                    ahora,
                    ResultadoSolicitudQr.CONFIRMADA,
                    "Reserva confirmada: " + descripcionConfirmada
            );
            em.persist(registro);

            tx.commit();
            return new ResultadoUnitario(TipoUnitario.CONFIRMADA, nuevoMiembroCreado, descripcionConfirmada);
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            em.close();
            em = null;
            try {
                // Si era un miembro nuevo, el rollback lo revirtió; no asociar su ID inexistente en la auditoría.
                Long miembroExistenteId = miembroExistente != null ? miembroExistente.getId() : null;
                boolean registrada = registrarRechazoDefinitivo(
                        formId,
                        responseId,
                        correo,
                        claseId,
                        miembroExistenteId,
                        respuesta.getFechaEnvioLocal(),
                        ahora,
                        ex.getMessage()
                );
                if (!registrada) {
                    return new ResultadoUnitario(TipoUnitario.OMITIDA, false, null);
                }
            } catch (RuntimeException dbEx) {
                return new ResultadoUnitario(
                        TipoUnitario.ERROR_TEMPORAL,
                        false,
                        "Error temporal de base de datos al registrar el rechazo: " + dbEx.getMessage()
                );
            }
            String prefijo = correo != null && !correo.isBlank() ? correo + ": " : "";
            return new ResultadoUnitario(TipoUnitario.RECHAZADA, false, prefijo + ex.getMessage());
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            if (esViolacionUnicaSolicitud(ex)) {
                return new ResultadoUnitario(TipoUnitario.OMITIDA, false, null);
            }
            return new ResultadoUnitario(
                    TipoUnitario.ERROR_TEMPORAL,
                    false,
                    "Error temporal de base de datos al procesar solicitudes: " + ex.getMessage()
            );
        } finally {
            if (em != null && em.isOpen()) {
                em.close();
            }
        }
    }

    private Miembro crearNuevoMiembroEnTransaccion(
            EntityManager em,
            String correo,
            RespuestaFormularioQr respuesta,
            LocalDate fechaInicio
    ) {
        String nombre = limpiarTexto(respuesta.nombreCompleto());
        String documento = limpiarTexto(respuesta.documento());
        String planNombre = limpiarTexto(respuesta.planMembresia());

        if (nombre == null && documento == null && planNombre == null) {
            throw new ReglaNegocioException(
                    "No existe un miembro registrado con el correo " + correo
                            + ". Complete Nombre completo, Documento de identificación y Plan de membresía para darle de alta."
            );
        }
        if (nombre == null) {
            throw new ReglaNegocioException(
                    "Falta el Nombre completo para registrar al nuevo miembro (" + correo + ")."
            );
        }
        if (documento == null) {
            throw new ReglaNegocioException(
                    "Falta el Documento de identificación para registrar al nuevo miembro (" + correo + ")."
            );
        }
        if (planNombre == null) {
            throw new ReglaNegocioException(
                    "Falta seleccionar el Plan de membresía para registrar al nuevo miembro (" + correo + ")."
            );
        }

        if (miembroDAO.existeDocumentoDuplicado(em, documento, null)) {
            throw new ReglaNegocioException(
                    "Ya existe un miembro registrado con el documento " + documento
                            + " asociado a otro correo."
            );
        }

        PlanMembresia plan = planDAO.buscarPorNombreExacto(em, planNombre);
        if (plan == null) {
            throw new ReglaNegocioException(
                    "El plan de membresía \"" + planNombre + "\" no existe en Titan Athletics."
            );
        }

        Miembro nuevo = new Miembro();
        nuevo.setNombreCompleto(recortar(nombre, 120));
        nuevo.setDocumento(recortar(documento, 40));
        nuevo.setTelefono(recortar(limpiarTexto(respuesta.telefono()), 25));
        nuevo.setCorreo(recortar(correo, 120));
        nuevo.setPlan(plan);
        nuevo.setFechaInicio(fechaInicio);
        nuevo.setFechaFin(MiembroService.calcularFechaFin(fechaInicio, plan.getDuracionDias()));

        em.persist(nuevo);
        em.flush();
        return nuevo;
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

    static Long resolverClaseId(String claseIdTexto, String claseOpcionTexto) {
        if (claseIdTexto != null && !claseIdTexto.isBlank()) {
            return parsearLongPositivo(claseIdTexto.trim());
        }
        if (claseOpcionTexto != null && !claseOpcionTexto.isBlank()) {
            String limpio = claseOpcionTexto.trim();
            int fin = 0;
            while (fin < limpio.length() && Character.isDigit(limpio.charAt(fin))) {
                fin++;
            }
            if (fin > 0) {
                return parsearLongPositivo(limpio.substring(0, fin));
            }
        }
        return null;
    }

    private static Long parsearLongPositivo(String texto) {
        try {
            long id = Long.parseLong(texto);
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

    private static String limpiarTexto(String texto) {
        if (texto == null) {
            return null;
        }
        String t = texto.trim();
        return t.isEmpty() ? null : t;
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

    private record ResultadoUnitario(TipoUnitario tipo, boolean nuevoMiembroCreado, String mensaje) {
    }
}

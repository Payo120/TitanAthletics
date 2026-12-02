package org.example.titanathletics.service;

import org.example.titanathletics.dao.SolicitudReservaQrDAO;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.integracion.ErrorConexionGoogleFormsException;
import org.example.titanathletics.integracion.FuenteRespuestasFormulario;
import org.example.titanathletics.integracion.RespuestaFormularioQr;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.EstadoAsistencia;
import org.example.titanathletics.model.EstadoReserva;
import org.example.titanathletics.model.Miembro;
import org.example.titanathletics.model.PlanMembresia;
import org.example.titanathletics.model.Reserva;
import org.example.titanathletics.model.ResultadoSolicitudQr;
import org.example.titanathletics.model.SolicitudReservaQr;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de integración contra PostgreSQL real (titan_athletics_test) usando respuestas
 * simuladas de Google Forms para verificar las 6 reglas críticas del flujo QR -> Actualizar.
 */
class SincronizacionReservasQrPostgreSQLTest {

    private final PlanMembresiaService planService = new PlanMembresiaService();
    private final MiembroService miembroService = new MiembroService();
    private final ClaseDeportivaService claseService = new ClaseDeportivaService();
    private final ReservaService reservaService = new ReservaService();
    private final SolicitudReservaQrDAO solicitudDAO = new SolicitudReservaQrDAO();
    private final SincronizacionReservasQrService syncService = new SincronizacionReservasQrService();

    @BeforeAll
    static void verificarPostgreSQLPrueba() {
        String url = obtenerProp("DB_URL");
        String user = obtenerProp("DB_USER");
        String password = obtenerProp("DB_PASSWORD");
        Assumptions.assumeTrue(
                url != null && user != null && password != null && url.contains("test"),
                "Pruebas omitidas: configure DB_URL (base de prueba), DB_USER y DB_PASSWORD."
        );
        JPAUtil.getEntityManagerFactory();
    }

    @AfterAll
    static void cerrarJpa() {
        JPAUtil.cerrar();
    }

    @Test
    void claseCon2CuposYSolicitudValidaConfirmaYNoDuplicaAlReactualizarNiReiniciar() {
        String sufijo = sufijoUnico();
        PlanMembresia plan = planService.crear("Plan QR 1 " + sufijo, 30, "Plan prueba QR");
        Miembro miembro = miembroService.crear(
                "Ana QR Vigente", "QR-DOC1-" + sufijo, "8800-0001", "ana.qr." + sufijo + "@gmail.com",
                plan.getId(), LocalDate.now().minusDays(2)
        );
        ClaseDeportiva clase = claseService.crear(
                "Spinning QR " + sufijo, "Laura Espinoza", LocalDate.now().plusDays(2), LocalTime.of(18, 0), 2
        );

        String formId = "FORM-QR-" + sufijo;
        RespuestaFormularioQr respuesta = new RespuestaFormularioQr(
                "RESP-A1-" + sufijo,
                miembro.getCorreo().toUpperCase(), // prueba insensibilidad a mayúsculas
                String.valueOf(clase.getId()),
                clase.getActividad(),
                Instant.now().minusSeconds(30)
        );
        FuenteRespuestasFormulario fuente = id -> List.of(respuesta);

        // 1. Primer «Actualizar»: pasa de 2 cupos a 1 cupo y crea reserva real
        ResultadoSincronizacionQr r1 = syncService.sincronizar(formId, fuente);
        assertEquals(1, r1.getConfirmadas());
        assertEquals(0, r1.getRechazadas());
        assertEquals("1 reserva confirmada.", r1.construirResumenBreve());

        ClaseDeportiva recargada = buscarClasePorId(clase.getId());
        assertEquals(1, recargada.getReservasConfirmadas());
        assertEquals(1, recargada.getCupoDisponible());

        List<Reserva> reservasMiembro = reservaService.buscar(miembro.getDocumento(), EstadoReserva.CONFIRMADA);
        assertEquals(1, reservasMiembro.size());
        assertEquals(clase.getId(), reservasMiembro.get(0).getClase().getId());
        assertEquals(EstadoAsistencia.PENDIENTE, reservasMiembro.get(0).getAsistencia());

        SolicitudReservaQr auditoria = solicitudDAO.buscarPorFormularioYRespuesta(formId, respuesta.responseId());
        assertNotNull(auditoria);
        assertEquals(ResultadoSolicitudQr.CONFIRMADA, auditoria.getResultado());

        // 2. Segundo «Actualizar» con la misma respuesta: mantiene 1 reserva y 1 cupo
        ResultadoSincronizacionQr r2 = syncService.sincronizar(formId, fuente);
        assertEquals(0, r2.getConfirmadas());
        assertEquals(0, r2.getRechazadas());
        assertEquals(1, r2.getOmitidasYaProcesadas());
        assertEquals(1, buscarClasePorId(clase.getId()).getCupoDisponible());

        // 3. Simulación de reinicio de la aplicación (cierre y reapertura de EntityManagerFactory)
        JPAUtil.cerrar();
        ResultadoSincronizacionQr r3 = new SincronizacionReservasQrService().sincronizar(formId, fuente);
        assertEquals(0, r3.getConfirmadas());
        assertEquals(1, r3.getOmitidasYaProcesadas());
        assertEquals(1, buscarClasePorId(clase.getId()).getCupoDisponible());
    }

    @Test
    void dosMiembrosSolicitanUltimoLugarSoloElPrimeroObtieneReservaYQuedanCeroCupos() {
        String sufijo = sufijoUnico();
        PlanMembresia plan = planService.crear("Plan QR 2 " + sufijo, 30, "Plan último cupo");
        Miembro primero = miembroService.crear(
                "Primero En Enviar", "QR-DOC2A-" + sufijo, null, "primero." + sufijo + "@gmail.com",
                plan.getId(), LocalDate.now().minusDays(1)
        );
        Miembro segundo = miembroService.crear(
                "Segundo En Enviar", "QR-DOC2B-" + sufijo, null, "segundo." + sufijo + "@gmail.com",
                plan.getId(), LocalDate.now().minusDays(1)
        );
        ClaseDeportiva claseUltimoCupo = claseService.crear(
                "Boxeo Último Cupo " + sufijo, "Roberto Chávez", LocalDate.now().plusDays(3), LocalTime.of(19, 0), 1
        );

        Instant tPrimero = Instant.parse("2026-12-01T10:00:01Z");
        Instant tSegundo = Instant.parse("2026-12-01T10:00:08Z");

        // Las devolvemos desordenadas a propósito para verificar que se procesan por orden de envío
        RespuestaFormularioQr respTarde = new RespuestaFormularioQr(
                "RESP-TARDE-" + sufijo, segundo.getCorreo(), String.valueOf(claseUltimoCupo.getId()), "Boxeo", tSegundo
        );
        RespuestaFormularioQr respTemprano = new RespuestaFormularioQr(
                "RESP-TEMPRANO-" + sufijo, primero.getCorreo(), String.valueOf(claseUltimoCupo.getId()), "Boxeo", tPrimero
        );

        String formId = "FORM-ULTIMO-" + sufijo;
        ResultadoSincronizacionQr resultado = syncService.sincronizar(formId, id -> List.of(respTarde, respTemprano));

        assertEquals(1, resultado.getConfirmadas());
        assertEquals(1, resultado.getRechazadas());
        assertTrue(resultado.getDetallesRechazadas().get(0).contains("La clase ya está llena"));

        ClaseDeportiva recargada = buscarClasePorId(claseUltimoCupo.getId());
        assertEquals(1, recargada.getReservasConfirmadas());
        assertEquals(0, recargada.getCupoDisponible());

        // Solo el primer miembro obtuvo la reserva
        assertEquals(1, reservaService.buscar(primero.getDocumento(), EstadoReserva.CONFIRMADA).size());
        assertEquals(0, reservaService.buscar(segundo.getDocumento(), EstadoReserva.CONFIRMADA).size());

        // El rechazo quedó registrado como definitivo (no se reprocesa)
        SolicitudReservaQr regRechazo = solicitudDAO.buscarPorFormularioYRespuesta(formId, respTarde.responseId());
        assertNotNull(regRechazo);
        assertEquals(ResultadoSolicitudQr.RECHAZADA, regRechazo.getResultado());
    }

    @Test
    void miembroVencidoCorreoInexistenteODuplicadoYClaseInvalidaSeRechazanSinConsumirCupo() {
        String sufijo = sufijoUnico();
        PlanMembresia plan = planService.crear("Plan QR 3 " + sufijo, 10, "Plan validaciones");
        Miembro vencido = miembroService.crear(
                "Miembro Vencido QR", "QR-DOC3V-" + sufijo, null, "vencido." + sufijo + "@gmail.com",
                plan.getId(), LocalDate.now().minusDays(25)
        );
        String correoDup = "duplicado." + sufijo + "@gmail.com";
        miembroService.crear("Dup 1", "QR-DOC3D1-" + sufijo, null, correoDup, plan.getId(), LocalDate.now().minusDays(1));
        miembroService.crear("Dup 2", "QR-DOC3D2-" + sufijo, null, correoDup, plan.getId(), LocalDate.now().minusDays(1));
        Miembro valido = miembroService.crear(
                "Miembro Válido", "QR-DOC3OK-" + sufijo, null, "valido." + sufijo + "@gmail.com",
                plan.getId(), LocalDate.now().minusDays(1)
        );

        ClaseDeportiva clase = claseService.crear(
                "Yoga Validación " + sufijo, "Fernanda Salgado", LocalDate.now().plusDays(2), LocalTime.of(8, 0), 2
        );

        Instant base = Instant.now().minusSeconds(60);
        List<RespuestaFormularioQr> solicitudes = List.of(
                new RespuestaFormularioQr("R-VENC-" + sufijo, vencido.getCorreo(), String.valueOf(clase.getId()), "Yoga", base),
                new RespuestaFormularioQr("R-NOEX-" + sufijo, "nadie." + sufijo + "@gmail.com", String.valueOf(clase.getId()), "Yoga", base.plusSeconds(1)),
                new RespuestaFormularioQr("R-DUP-" + sufijo, correoDup, String.valueOf(clase.getId()), "Yoga", base.plusSeconds(2)),
                new RespuestaFormularioQr("R-BADID-" + sufijo, valido.getCorreo(), "id-alterado", "Yoga", base.plusSeconds(3))
        );

        ResultadoSincronizacionQr res = syncService.sincronizar("FORM-VAL-" + sufijo, id -> solicitudes);

        assertEquals(0, res.getConfirmadas());
        assertEquals(4, res.getRechazadas());
        assertTrue(res.getDetallesRechazadas().stream().anyMatch(m -> m.contains("vencida")));
        assertTrue(res.getDetallesRechazadas().stream().anyMatch(m -> m.contains("Nombre completo")));
        assertTrue(res.getDetallesRechazadas().stream().anyMatch(m -> m.contains("varios miembros")));
        assertTrue(res.getDetallesRechazadas().stream().anyMatch(m -> m.contains("identificador de clase")));

        // Ningún cupo fue consumido
        assertEquals(2, buscarClasePorId(clase.getId()).getCupoDisponible());
    }

    @Test
    void miembroNuevoSeRegistraYReservaEnUnaSolaTransaccionYBajaCupo() {
        String sufijo = sufijoUnico();
        String nombrePlan = "Plan Alta QR " + sufijo;
        planService.crear(nombrePlan, 30, "Plan alta automática QR");
        ClaseDeportiva clase = claseService.crear(
                "Funcional Alta QR " + sufijo, "Carlos Méndez", LocalDate.now().plusDays(2), LocalTime.of(17, 0), 2
        );

        String correoNuevo = "nuevo.alta." + sufijo + "@gmail.com";
        String docNuevo = "QR-ALTA-" + sufijo;
        String formId = "FORM-ALTA-" + sufijo;
        RespuestaFormularioQr solicitud = new RespuestaFormularioQr(
                "RESP-ALTA-1-" + sufijo,
                correoNuevo,
                null, // clase elegida por desplegable de opciones en lugar de ID prerrellenado
                null,
                clase.getId() + " | Funcional Alta QR",
                "Mario Torres Alta",
                docNuevo,
                "8777-1234",
                nombrePlan,
                Instant.now().minusSeconds(10)
        );

        ResultadoSincronizacionQr r1 = syncService.sincronizar(formId, id -> List.of(solicitud));
        assertEquals(1, r1.getConfirmadas());
        assertEquals(1, r1.getMiembrosCreados());
        assertEquals(0, r1.getRechazadas());
        assertTrue(r1.construirResumenBreve().contains("1 nuevo miembro registrado y 1 reserva confirmada"));

        List<Miembro> creados = miembroService.buscar(docNuevo);
        assertEquals(1, creados.size());
        Miembro nuevo = creados.get(0);
        assertEquals("Mario Torres Alta", nuevo.getNombreCompleto());
        assertEquals(correoNuevo, nuevo.getCorreo());
        assertEquals(LocalDate.now(), nuevo.getFechaInicio());
        assertEquals(LocalDate.now().plusDays(29), nuevo.getFechaFin());

        List<Reserva> reservas = reservaService.buscar(docNuevo, EstadoReserva.CONFIRMADA);
        assertEquals(1, reservas.size());
        assertEquals(clase.getId(), reservas.get(0).getClase().getId());
        assertEquals(1, buscarClasePorId(clase.getId()).getCupoDisponible());

        // Segundo «Actualizar» no vuelve a crear miembro ni reserva
        ResultadoSincronizacionQr r2 = syncService.sincronizar(formId, id -> List.of(solicitud));
        assertEquals(0, r2.getConfirmadas());
        assertEquals(0, r2.getMiembrosCreados());
        assertEquals(1, r2.getOmitidasYaProcesadas());
        assertEquals(1, buscarClasePorId(clase.getId()).getCupoDisponible());
    }

    @Test
    void miembroNuevoConClaseLlenaODocumentoDuplicadoHaceRollbackCompletoSinCrearHuerfano() {
        String sufijo = sufijoUnico();
        String nombrePlan = "Plan Rollback QR " + sufijo;
        PlanMembresia plan = planService.crear(nombrePlan, 15, "Plan rollback");
        Miembro yaInscrito = miembroService.crear(
                "Inscrito Previo", "DOC-EXISTE-" + sufijo, null, "previo." + sufijo + "@gmail.com",
                plan.getId(), LocalDate.now().minusDays(1)
        );
        ClaseDeportiva claseLlena = claseService.crear(
                "Clase Llena Rollback " + sufijo, "Laura Espinoza", LocalDate.now().plusDays(2), LocalTime.of(18, 0), 1
        );
        reservaService.confirmarReserva(yaInscrito.getId(), claseLlena.getId());
        ClaseDeportiva claseDisponible = claseService.crear(
                "Clase Libre Rollback " + sufijo, "Laura Espinoza", LocalDate.now().plusDays(3), LocalTime.of(18, 0), 3
        );

        Instant base = Instant.now().minusSeconds(20);
        String docNoDebeCrearse = "DOC-NO-HUERFANO-" + sufijo;
        RespuestaFormularioQr reqClaseLlena = new RespuestaFormularioQr(
                "RESP-RB1-" + sufijo, "huerfano." + sufijo + "@gmail.com",
                String.valueOf(claseLlena.getId()), null, null,
                "Persona Sin Cupo", docNoDebeCrearse, null, nombrePlan, base
        );
        RespuestaFormularioQr reqDocDuplicado = new RespuestaFormularioQr(
                "RESP-RB2-" + sufijo, "otro.correo." + sufijo + "@gmail.com",
                String.valueOf(claseDisponible.getId()), null, null,
                "Otro Nombre", yaInscrito.getDocumento(), null, nombrePlan, base.plusSeconds(1)
        );

        String formId = "FORM-RB-" + sufijo;
        ResultadoSincronizacionQr res = syncService.sincronizar(formId, id -> List.of(reqClaseLlena, reqDocDuplicado));

        assertEquals(0, res.getConfirmadas());
        assertEquals(0, res.getMiembrosCreados());
        assertEquals(2, res.getRechazadas());
        assertTrue(res.getDetallesRechazadas().stream().anyMatch(m -> m.contains("llena")));
        assertTrue(res.getDetallesRechazadas().stream().anyMatch(m -> m.contains("documento")));

        // Rollback completo: el miembro de la clase llena NO debe existir en la tabla miembro
        assertEquals(0, miembroService.buscar(docNoDebeCrearse).size());
        assertEquals(3, buscarClasePorId(claseDisponible.getId()).getCupoDisponible());
        assertNotNull(solicitudDAO.buscarPorFormularioYRespuesta(formId, reqClaseLlena.responseId()));
        assertNotNull(solicitudDAO.buscarPorFormularioYRespuesta(formId, reqDocDuplicado.responseId()));
    }

    @Test
    void reservaCanceladaDespuesDeProcesarseNoSeReactivaAlVolverAActualizar() {
        String sufijo = sufijoUnico();
        PlanMembresia plan = planService.crear("Plan QR 4 " + sufijo, 30, "Plan cancelación");
        Miembro miembro = miembroService.crear(
                "Sofía Cancelación", "QR-DOC4-" + sufijo, null, "cancel." + sufijo + "@gmail.com",
                plan.getId(), LocalDate.now().minusDays(2)
        );
        ClaseDeportiva clase = claseService.crear(
                "Cross QR " + sufijo, "Carlos Méndez", LocalDate.now().plusDays(2), LocalTime.of(17, 0), 2
        );

        String formId = "FORM-CANCEL-" + sufijo;
        RespuestaFormularioQr envioOriginal = new RespuestaFormularioQr(
                "RESP-ORIG-" + sufijo, miembro.getCorreo(), String.valueOf(clase.getId()), "Cross", Instant.now().minusSeconds(20)
        );

        // 1. Se confirma desde QR (2 -> 1 cupo)
        ResultadoSincronizacionQr r1 = syncService.sincronizar(formId, id -> List.of(envioOriginal));
        assertEquals(1, r1.getConfirmadas());
        assertEquals(1, buscarClasePorId(clase.getId()).getCupoDisponible());

        // 2. Recepción cancela manualmente la reserva (1 -> 2 cupos)
        Reserva confirmada = reservaService.buscar(miembro.getDocumento(), EstadoReserva.CONFIRMADA).get(0);
        reservaService.cancelarReserva(confirmada.getId());
        assertEquals(2, buscarClasePorId(clase.getId()).getCupoDisponible());

        // 3. Al pulsar «Actualizar» de nuevo, el envío antiguo NO reactiva la reserva
        ResultadoSincronizacionQr r2 = syncService.sincronizar(formId, id -> List.of(envioOriginal));
        assertEquals(0, r2.getConfirmadas());
        assertEquals(1, r2.getOmitidasYaProcesadas());
        assertEquals(0, reservaService.buscar(miembro.getDocumento(), EstadoReserva.CONFIRMADA).size());
        assertEquals(2, buscarClasePorId(clase.getId()).getCupoDisponible());
    }

    @Test
    void falloTemporalDeGooglePermiteConsultarDatosLocalesYReintentarDespues() {
        String sufijo = sufijoUnico();
        PlanMembresia plan = planService.crear("Plan QR 5 " + sufijo, 30, "Plan reintento");
        Miembro miembro = miembroService.crear(
                "Elena Reintento", "QR-DOC5-" + sufijo, null, "reintento." + sufijo + "@gmail.com",
                plan.getId(), LocalDate.now().minusDays(1)
        );
        ClaseDeportiva clase = claseService.crear(
                "HIIT Reintento " + sufijo, "Carlos Méndez", LocalDate.now().plusDays(2), LocalTime.of(16, 0), 2
        );

        String formId = "FORM-RETRY-" + sufijo;
        RespuestaFormularioQr solicitud = new RespuestaFormularioQr(
                "RESP-RETRY-" + sufijo, miembro.getCorreo(), String.valueOf(clase.getId()), "HIIT", Instant.now()
        );
        AtomicBoolean simularFallo = new AtomicBoolean(true);
        FuenteRespuestasFormulario fuenteIntermitente = id -> {
            if (simularFallo.get()) {
                throw new ErrorConexionGoogleFormsException("Google Forms API no respondió (timeout simulado)");
            }
            return List.of(solicitud);
        };

        // 1. Fallo temporal: informa el error, NO marca la respuesta como procesada y los datos locales siguen intactos
        ResultadoSincronizacionQr fallo = syncService.sincronizar(formId, fuenteIntermitente);
        assertTrue(fallo.huboErrorTemporal());
        assertEquals(0, fallo.getConfirmadas());
        assertTrue(fallo.construirResumenBreve().contains("datos locales"));
        assertEquals(2, buscarClasePorId(clase.getId()).getCupoDisponible());

        // 2. Al recuperarse Google, el reintento procesa la respuesta normalmente (2 -> 1 cupo)
        simularFallo.set(false);
        ResultadoSincronizacionQr recuperado = syncService.sincronizar(formId, fuenteIntermitente);
        assertFalse(recuperado.huboErrorTemporal());
        assertEquals(1, recuperado.getConfirmadas());
        assertEquals(1, buscarClasePorId(clase.getId()).getCupoDisponible());
    }

    @Test
    void evitaDosSincronizacionesSimultaneas() throws Exception {
        SincronizacionReservasQrService servicioLocal = new SincronizacionReservasQrService();
        CountDownLatch dentroDeFuente = new CountDownLatch(1);
        CountDownLatch liberarFuente = new CountDownLatch(1);

        FuenteRespuestasFormulario fuenteLenta = id -> {
            dentroDeFuente.countDown();
            try {
                liberarFuente.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return List.of();
        };

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<ResultadoSincronizacionQr> primera = pool.submit(
                    () -> servicioLocal.sincronizar("FORM-CONC", fuenteLenta)
            );
            assertTrue(dentroDeFuente.await(5, TimeUnit.SECONDS));

            // Una segunda llamada mientras la primera sigue activa debe rechazarse sin solaparse
            ResultadoSincronizacionQr segunda = servicioLocal.sincronizar("FORM-CONC", id -> List.of());
            assertTrue(segunda.isOmitidaPorConcurrencia());

            liberarFuente.countDown();
            ResultadoSincronizacionQr finPrimera = primera.get(5, TimeUnit.SECONDS);
            assertFalse(finPrimera.isOmitidaPorConcurrencia());
            assertFalse(servicioLocal.estaSincronizando());
        } finally {
            pool.shutdownNow();
        }
    }

    private ClaseDeportiva buscarClasePorId(Long id) {
        return claseService.listarTodas().stream()
                .filter(c -> id.equals(c.getId()))
                .findFirst()
                .orElseThrow();
    }

    private static String sufijoUnico() {
        return String.valueOf(System.nanoTime() % 1_000_000L);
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

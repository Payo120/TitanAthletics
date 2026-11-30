package org.example.titanathletics.service;

import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.EstadoAsistencia;
import org.example.titanathletics.model.EstadoReserva;
import org.example.titanathletics.model.Miembro;
import org.example.titanathletics.model.PlanMembresia;
import org.example.titanathletics.model.Reserva;
import org.example.titanathletics.report.FilaResumenActividad;
import org.example.titanathletics.report.ReporteService;
import org.example.titanathletics.report.ResultadoReporte;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de integración contra una base PostgreSQL de prueba separada (titan_athletics_test).
 * Se ejecutan automáticamente cuando están definidas DB_URL, DB_USER y DB_PASSWORD;
 * en entornos sin PostgreSQL se omiten de forma controlada.
 */
class FlujoIntegracionPostgreSQLTest {

    private final PlanMembresiaService planService = new PlanMembresiaService();
    private final MiembroService miembroService = new MiembroService();
    private final ClaseDeportivaService claseService = new ClaseDeportivaService();
    private final ReservaService reservaService = new ReservaService();
    private final AsistenciaService asistenciaService = new AsistenciaService();
    private final ReporteService reporteService = new ReporteService();

    @BeforeAll
    static void verificarEntornoPostgreSQL() {
        String url = obtenerProp("DB_URL");
        String user = obtenerProp("DB_USER");
        String password = obtenerProp("DB_PASSWORD");
        Assumptions.assumeTrue(
                url != null && user != null && password != null && url.contains("test"),
                "Pruebas de integración PostgreSQL omitidas: defina DB_URL (base de prueba), DB_USER y DB_PASSWORD."
        );
        // Fuerza validación de esquema (hibernate.hbm2ddl.auto=validate) al inicializar JPAUtil.
        JPAUtil.getEntityManagerFactory();
    }

    @AfterAll
    static void cerrarJpa() {
        JPAUtil.cerrar();
    }

    @Test
    void verificarFlujoCompletoReglasNegocioYReportes() throws Exception {
        LocalDate hoy = LocalDate.now();
        String sufijo = String.valueOf(System.nanoTime() % 100000);

        // 1. Crear plan y verificar cálculo inclusivo de vigencia (inicio + duración - 1).
        PlanMembresia planPrueba = planService.crear("Plan Integración " + sufijo, 10, "Plan temporal de prueba");
        LocalDate inicioMiembro = hoy.minusDays(2);
        Miembro miembro1 = miembroService.crear(
                "Lucía Peña Prueba", "DOC-1-" + sufijo, "8800-1111", "lucia@prueba.com",
                planPrueba.getId(), inicioMiembro
        );
        assertEquals(inicioMiembro.plusDays(9), miembro1.getFechaFin(), "Vigencia inclusiva: inicio + 10 - 1");

        // 2. Editar duración del plan NO debe alterar vigencias ya guardadas.
        planService.actualizar(planPrueba.getId(), planPrueba.getNombre(), 30, "Duración editada");
        Miembro miembroRecargado = miembroService.buscar("DOC-1-" + sufijo).get(0);
        assertEquals(inicioMiembro.plusDays(9), miembroRecargado.getFechaFin());

        // 3. No se puede eliminar un plan con miembros asociados.
        ReglaNegocioException exEliminarPlan = assertThrows(
                ReglaNegocioException.class,
                () -> planService.eliminar(planPrueba.getId())
        );
        assertTrue(exEliminarPlan.getMessage().contains("El plan tiene miembros asociados"));

        // 4. Miembro con vigencia futura todavía no está vigente y no puede reservar.
        Miembro miembroFuturo = miembroService.crear(
                "Carlos Futuro", "DOC-F-" + sufijo, null, null,
                planPrueba.getId(), hoy.plusDays(5)
        );
        Miembro miembro2 = miembroService.crear(
                "Elena Vigente", "DOC-2-" + sufijo, null, null,
                planPrueba.getId(), hoy.minusDays(2)
        );

        // 5. Programar clase futura con cupo 1 y verificar bloqueo de miembro no vigente, duplicado y exceso de cupo.
        ClaseDeportiva claseCupoUno = claseService.crear(
                "Calistenia Prueba " + sufijo, "Instructor Demo", hoy.plusDays(2), LocalTime.of(16, 0), 1
        );

        assertThrows(
                ReglaNegocioException.class,
                () -> reservaService.confirmarReserva(miembroFuturo.getId(), claseCupoUno.getId()),
                "Antes de la fecha de inicio la membresía todavía no está vigente"
        );

        Reserva r1 = reservaService.confirmarReserva(miembro1.getId(), claseCupoUno.getId());
        assertEquals(EstadoReserva.CONFIRMADA, r1.getEstado());
        assertEquals(EstadoAsistencia.PENDIENTE, r1.getAsistencia());

        // Impedir duplicado
        assertThrows(
                ReglaNegocioException.class,
                () -> reservaService.confirmarReserva(miembro1.getId(), claseCupoUno.getId())
        );

        // Impedir exceso de cupo
        ReglaNegocioException exLlena = assertThrows(
                ReglaNegocioException.class,
                () -> reservaService.confirmarReserva(miembro2.getId(), claseCupoUno.getId())
        );
        assertTrue(exLlena.getMessage().contains("La clase ya está llena"));

        // 6. Cancelar reserva libera el cupo y permite reservar a miembro2; luego aumentar cupo y reactivar a miembro1.
        reservaService.cancelarReserva(r1.getId());
        Reserva r2 = reservaService.confirmarReserva(miembro2.getId(), claseCupoUno.getId());
        assertEquals(EstadoReserva.CONFIRMADA, r2.getEstado());

        // Impedir reducir cupo por debajo de confirmadas (y permitir aumentar a 2)
        claseService.actualizar(claseCupoUno.getId(), claseCupoUno.getActividad(), claseCupoUno.getInstructor(),
                claseCupoUno.getFecha(), claseCupoUno.getHora(), 2);

        // Reactivación reutiliza el mismo registro de reserva y deja asistencia pendiente
        Reserva r1Reactivada = reservaService.confirmarReserva(miembro1.getId(), claseCupoUno.getId());
        assertEquals(r1.getId(), r1Reactivada.getId(), "Debe reactivar el registro existente");
        assertEquals(EstadoReserva.CONFIRMADA, r1Reactivada.getEstado());
        assertEquals(EstadoAsistencia.PENDIENTE, r1Reactivada.getAsistencia());

        // Impedir reducir cupo de 2 a 1 con 2 confirmadas
        assertThrows(
                ReglaNegocioException.class,
                () -> claseService.actualizar(claseCupoUno.getId(), claseCupoUno.getActividad(), claseCupoUno.getInstructor(),
                        claseCupoUno.getFecha(), claseCupoUno.getHora(), 1)
        );

        // Reprogramar clase a una fecha donde miembro1 ya estará vencido debe fallar
        assertThrows(
                ReglaNegocioException.class,
                () -> claseService.actualizar(claseCupoUno.getId(), claseCupoUno.getActividad(), claseCupoUno.getInstructor(),
                        miembro1.getFechaFin().plusDays(2), LocalTime.of(16, 0), 2)
        );

        // 7. Concurrencia sobre el último cupo (dos hilos intentando reservar simultáneamente con cupo = 1).
        ClaseDeportiva claseConcurrente = claseService.crear(
                "Carrera Cupo " + sufijo, "Instructor Concurrencia", hoy.plusDays(3), LocalTime.of(10, 0), 1
        );
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> intento1 = () -> {
                try {
                    reservaService.confirmarReserva(miembro1.getId(), claseConcurrente.getId());
                    return true;
                } catch (ReglaNegocioException ex) {
                    return false;
                }
            };
            Callable<Boolean> intento2 = () -> {
                try {
                    reservaService.confirmarReserva(miembro2.getId(), claseConcurrente.getId());
                    return true;
                } catch (ReglaNegocioException ex) {
                    return false;
                }
            };
            Future<Boolean> f1 = pool.submit(intento1);
            Future<Boolean> f2 = pool.submit(intento2);
            int exitosos = (f1.get() ? 1 : 0) + (f2.get() ? 1 : 0);
            assertEquals(1, exitosos, "El bloqueo pesimista debe garantizar que solo un hilo ocupe el último cupo");
        } finally {
            pool.shutdownNow();
        }

        // 8. Clase pasada de prueba: registrar asistencia (Presente y Ausente) y conservar fecha/hora.
        ClaseDeportiva clasePasada = claseService.crear(
                "Fuerza Pasada " + sufijo, "Carlos Méndez", hoy.minusDays(1), LocalTime.of(9, 0), 5
        );
        // Reservar usando un momento simulado anterior al inicio de la clase pasada
        Reserva rp1 = reservaService.confirmarReserva(
                miembro1.getId(), clasePasada.getId(), LocalDateTime.of(hoy.minusDays(2), LocalTime.of(12, 0))
        );
        Reserva rp2 = reservaService.confirmarReserva(
                miembro2.getId(), clasePasada.getId(), LocalDateTime.of(hoy, LocalTime.of(8, 0)).minusDays(1)
        );
        // No se puede cambiar la fecha u hora de una clase que ya inició
        assertThrows(
                ReglaNegocioException.class,
                () -> claseService.actualizar(clasePasada.getId(), clasePasada.getActividad(), clasePasada.getInstructor(),
                        hoy.plusDays(4), LocalTime.of(9, 0), 5)
        );
        asistenciaService.registrarAsistencia(rp1.getId(), EstadoAsistencia.PRESENTE);
        asistenciaService.registrarAsistencia(rp2.getId(), EstadoAsistencia.AUSENTE);

        List<Reserva> confirmadasPasada = asistenciaService.listarInscritosConfirmados(clasePasada.getId());
        assertEquals(2, confirmadasPasada.size());

        // 9. Generar y exportar los cuatro reportes desde PostgreSQL real
        Path dirSalida = Path.of("target", "reportes-pg");
        Files.createDirectories(dirSalida);

        ResultadoReporte repMembresias = reporteService.generarMembresias(null, hoy, "TODOS");
        ResultadoReporte repReservas = reporteService.generarReservasPorClase(claseCupoUno);
        ResultadoReporte repAsistencia = reporteService.generarControlAsistencia(hoy.minusDays(7), hoy.plusDays(7), null);
        ResultadoReporte repResumen = reporteService.generarResumenActividad(hoy.minusDays(7), hoy.plusDays(7));

        assertEquals(3, repResumen.getFilas().size());
        FilaResumenActividad filaReservas = (FilaResumenActividad) repResumen.getFilas().get(2);
        assertTrue(filaReservas.getTotal() >= 3L);

        for (ResultadoReporte rep : List.of(repMembresias, repReservas, repAsistencia, repResumen)) {
            File pdf = dirSalida.resolve(rep.getTipo().getNombreArchivoSugerido()).toFile();
            reporteService.exportarAPdf(rep, pdf);
            assertNotNull(pdf);
            assertTrue(pdf.exists() && pdf.length() > 1000, "Debe generarse PDF válido para " + rep.getTipo());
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

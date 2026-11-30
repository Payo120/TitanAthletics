package org.example.titanathletics.dao;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.EstadoReserva;
import org.example.titanathletics.model.Miembro;
import org.example.titanathletics.model.Reserva;
import org.example.titanathletics.report.FilaAsistencia;
import org.example.titanathletics.report.FilaMembresia;
import org.example.titanathletics.report.FilaReservaClase;
import org.example.titanathletics.report.FilaResumenActividad;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * DAO especializado en consultas JPQL parametrizadas para los cuatro reportes de Titan Athletics.
 * Todos los datos relacionados se resuelven dentro del contexto de persistencia antes de cerrar el EntityManager.
 */
public class ReporteDAO {

    private static final DateTimeFormatter FMT_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * Reporte 1: Membresías activas y vencidas a una fecha de corte.
     * Regla: excluye membresías que todavía no iniciaban en la fecha de corte (fechaInicio <= fechaCorte).
     * Activo = fechaCorte dentro de [fechaInicio, fechaFin]; Vencido = fechaCorte > fechaFin.
     */
    public List<FilaMembresia> consultarMembresias(Long planId, LocalDate fechaCorte, String filtroEstado) {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            StringBuilder jpql = new StringBuilder(
                    "SELECT m FROM Miembro m JOIN FETCH m.plan p " +
                            "WHERE m.fechaInicio <= :fechaCorte "
            );

            if (planId != null) {
                jpql.append("AND p.id = :planId ");
            }
            if ("ACTIVO".equalsIgnoreCase(filtroEstado)) {
                jpql.append("AND m.fechaFin >= :fechaCorte ");
            } else if ("VENCIDO".equalsIgnoreCase(filtroEstado)) {
                jpql.append("AND m.fechaFin < :fechaCorte ");
            }
            jpql.append("ORDER BY m.nombreCompleto ASC");

            TypedQuery<Miembro> query = em.createQuery(jpql.toString(), Miembro.class)
                    .setParameter("fechaCorte", fechaCorte);
            if (planId != null) {
                query.setParameter("planId", planId);
            }

            List<Miembro> miembros = query.getResultList();
            List<FilaMembresia> filas = new ArrayList<>();
            for (Miembro m : miembros) {
                String estado = !fechaCorte.isAfter(m.getFechaFin()) ? "Activo" : "Vencido";
                filas.add(new FilaMembresia(
                        m.getNombreCompleto(),
                        m.getDocumento(),
                        m.getPlan().getNombre(),
                        m.getFechaInicio().format(FMT_FECHA),
                        m.getFechaFin().format(FMT_FECHA),
                        estado
                ));
            }
            return filas;
        }
    }

    /**
     * Reporte 2: Reservas confirmadas para una clase seleccionada.
     */
    public List<FilaReservaClase> consultarReservasPorClase(Long claseId) {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            List<Reserva> reservas = em.createQuery(
                    "SELECT r FROM Reserva r " +
                            "JOIN FETCH r.miembro m " +
                            "JOIN FETCH m.plan p " +
                            "JOIN FETCH r.clase c " +
                            "WHERE c.id = :claseId AND r.estado = :estado " +
                            "ORDER BY m.nombreCompleto ASC",
                    Reserva.class
            )
                    .setParameter("claseId", claseId)
                    .setParameter("estado", EstadoReserva.CONFIRMADA)
                    .getResultList();

            List<FilaReservaClase> filas = new ArrayList<>();
            for (Reserva r : reservas) {
                filas.add(new FilaReservaClase(
                        r.getMiembro().getNombreCompleto(),
                        r.getMiembro().getDocumento(),
                        r.getMiembro().getPlan().getNombre(),
                        r.getFechaRegistroFormateada(),
                        r.getAsistencia().getEtiqueta()
                ));
            }
            return filas;
        }
    }

    public ClaseDeportiva obtenerClase(Long claseId) {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            return em.find(ClaseDeportiva.class, claseId);
        }
    }

    /**
     * Reporte 3: Control de asistencia sobre reservas confirmadas dentro de un período inclusivo y clase opcional.
     */
    public List<FilaAsistencia> consultarControlAsistencia(LocalDate fechaDesde, LocalDate fechaHasta, Long claseId) {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            StringBuilder jpql = new StringBuilder(
                    "SELECT r FROM Reserva r " +
                            "JOIN FETCH r.clase c " +
                            "JOIN FETCH r.miembro m " +
                            "WHERE r.estado = :estado " +
                            "  AND c.fecha >= :fechaDesde " +
                            "  AND c.fecha <= :fechaHasta "
            );

            if (claseId != null) {
                jpql.append("AND c.id = :claseId ");
            }
            jpql.append("ORDER BY c.fecha ASC, c.hora ASC, m.nombreCompleto ASC");

            TypedQuery<Reserva> query = em.createQuery(jpql.toString(), Reserva.class)
                    .setParameter("estado", EstadoReserva.CONFIRMADA)
                    .setParameter("fechaDesde", fechaDesde)
                    .setParameter("fechaHasta", fechaHasta);
            if (claseId != null) {
                query.setParameter("claseId", claseId);
            }

            List<Reserva> reservas = query.getResultList();
            List<FilaAsistencia> filas = new ArrayList<>();
            for (Reserva r : reservas) {
                filas.add(new FilaAsistencia(
                        r.getClase().getFechaFormateada(),
                        r.getClase().getHoraFormateada(),
                        r.getClase().getActividad(),
                        r.getMiembro().getNombreCompleto(),
                        r.getMiembro().getDocumento(),
                        r.getAsistencia().getEtiqueta()
                ));
            }
            return filas;
        }
    }

    /**
     * Reporte 4: Resumen de actividad del período (fechas inclusivas):
     * 1) Miembros activos al cierre del período (fechaInicio <= fechaHasta <= fechaFin).
     * 2) Clases programadas dentro del rango [fechaDesde, fechaHasta].
     * 3) Reservas cuyo registro se creó dentro del rango [fechaDesde 00:00, fechaHasta + 1 00:00),
     *    incluyendo tanto confirmadas como canceladas.
     */
    public List<FilaResumenActividad> consultarResumenActividad(LocalDate fechaDesde, LocalDate fechaHasta) {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            long miembrosActivos = em.createQuery(
                    "SELECT COUNT(m) FROM Miembro m " +
                            "WHERE m.fechaInicio <= :fechaCierre AND m.fechaFin >= :fechaCierre",
                    Long.class
            ).setParameter("fechaCierre", fechaHasta).getSingleResult();

            long clasesProgramadas = em.createQuery(
                    "SELECT COUNT(c) FROM ClaseDeportiva c " +
                            "WHERE c.fecha >= :fechaDesde AND c.fecha <= :fechaHasta",
                    Long.class
            )
                    .setParameter("fechaDesde", fechaDesde)
                    .setParameter("fechaHasta", fechaHasta)
                    .getSingleResult();

            LocalDateTime inicioRango = fechaDesde.atStartOfDay();
            LocalDateTime finExclusivo = fechaHasta.plusDays(1).atStartOfDay();

            long reservasRegistradas = em.createQuery(
                    "SELECT COUNT(r) FROM Reserva r " +
                            "WHERE r.fechaRegistro >= :inicioRango AND r.fechaRegistro < :finExclusivo",
                    Long.class
            )
                    .setParameter("inicioRango", inicioRango)
                    .setParameter("finExclusivo", finExclusivo)
                    .getSingleResult();

            String cierreTexto = fechaHasta.format(FMT_FECHA);
            String rangoTexto = fechaDesde.format(FMT_FECHA) + " al " + cierreTexto;

            List<FilaResumenActividad> filas = new ArrayList<>();
            filas.add(new FilaResumenActividad(
                    "Miembros activos al cierre del período",
                    "Membresía vigente en la fecha de cierre (" + cierreTexto + ", inclusiva).",
                    miembrosActivos
            ));
            filas.add(new FilaResumenActividad(
                    "Clases programadas en el período",
                    "Clases con fecha dentro del rango del " + rangoTexto + " (fechas inclusivas).",
                    clasesProgramadas
            ));
            filas.add(new FilaResumenActividad(
                    "Reservas registradas en el período",
                    "Registros creados del " + rangoTexto + " (incluye confirmadas y canceladas).",
                    reservasRegistradas
            ));
            return filas;
        }
    }
}

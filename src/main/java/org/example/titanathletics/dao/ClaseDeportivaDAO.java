package org.example.titanathletics.dao;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.EstadoReserva;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * DAO para operaciones JPQL y bloqueo pesimista sobre {@link ClaseDeportiva}.
 */
public class ClaseDeportivaDAO {

    public List<ClaseDeportiva> listarTodasConCupo() {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            List<ClaseDeportiva> clases = em.createQuery(
                    "SELECT c FROM ClaseDeportiva c ORDER BY c.fecha DESC, c.hora DESC",
                    ClaseDeportiva.class
            ).getResultList();
            cargarReservasConfirmadas(em, clases);
            return clases;
        }
    }

    public List<ClaseDeportiva> buscarConCupo(String filtro) {
        if (filtro == null || filtro.isBlank()) {
            return listarTodasConCupo();
        }
        String patron = "%" + filtro.trim().toLowerCase() + "%";
        try (EntityManager em = JPAUtil.getEntityManager()) {
            List<ClaseDeportiva> clases = em.createQuery(
                    "SELECT c FROM ClaseDeportiva c " +
                            "WHERE LOWER(c.actividad) LIKE :patron " +
                            "   OR LOWER(c.instructor) LIKE :patron " +
                            "ORDER BY c.fecha DESC, c.hora DESC",
                    ClaseDeportiva.class
            ).setParameter("patron", patron).getResultList();
            cargarReservasConfirmadas(em, clases);
            return clases;
        }
    }

    /**
     * Devuelve las clases que ya iniciaron (fecha y hora <= referencia), usadas en Asistencia.
     */
    public List<ClaseDeportiva> listarClasesIniciadas(LocalDateTime referencia) {
        LocalDate hoy = referencia.toLocalDate();
        LocalTime horaActual = referencia.toLocalTime();
        try (EntityManager em = JPAUtil.getEntityManager()) {
            List<ClaseDeportiva> clases = em.createQuery(
                            "SELECT c FROM ClaseDeportiva c " +
                                    "WHERE c.fecha < :hoy OR (c.fecha = :hoy AND c.hora <= :horaActual) " +
                                    "ORDER BY c.fecha DESC, c.hora DESC",
                            ClaseDeportiva.class
                    )
                    .setParameter("hoy", hoy)
                    .setParameter("horaActual", horaActual)
                    .getResultList();
            cargarReservasConfirmadas(em, clases);
            return clases;
        }
    }

    /**
     * Devuelve las clases futuras (que aún no inician), útiles para facilitar nuevas reservas.
     */
    public List<ClaseDeportiva> listarClasesFuturas(LocalDateTime referencia) {
        LocalDate hoy = referencia.toLocalDate();
        LocalTime horaActual = referencia.toLocalTime();
        try (EntityManager em = JPAUtil.getEntityManager()) {
            List<ClaseDeportiva> clases = em.createQuery(
                            "SELECT c FROM ClaseDeportiva c " +
                                    "WHERE c.fecha > :hoy OR (c.fecha = :hoy AND c.hora > :horaActual) " +
                                    "ORDER BY c.fecha ASC, c.hora ASC",
                            ClaseDeportiva.class
                    )
                    .setParameter("hoy", hoy)
                    .setParameter("horaActual", horaActual)
                    .getResultList();
            cargarReservasConfirmadas(em, clases);
            return clases;
        }
    }

    public ClaseDeportiva buscarPorId(EntityManager em, Long id) {
        return em.find(ClaseDeportiva.class, id);
    }

    /**
     * Bloquea la fila de la clase en PostgreSQL (SELECT ... FOR UPDATE) dentro de la transacción activa.
     */
    public ClaseDeportiva buscarPorIdConBloqueo(EntityManager em, Long id) {
        return em.find(ClaseDeportiva.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    public long contarReservasTotales(EntityManager em, Long claseId) {
        return em.createQuery(
                "SELECT COUNT(r) FROM Reserva r WHERE r.clase.id = :claseId",
                Long.class
        ).setParameter("claseId", claseId).getSingleResult();
    }

    public long contarReservasConfirmadas(EntityManager em, Long claseId) {
        return em.createQuery(
                        "SELECT COUNT(r) FROM Reserva r WHERE r.clase.id = :claseId AND r.estado = :estado",
                        Long.class
                )
                .setParameter("claseId", claseId)
                .setParameter("estado", EstadoReserva.CONFIRMADA)
                .getSingleResult();
    }

    private void cargarReservasConfirmadas(EntityManager em, List<ClaseDeportiva> clases) {
        if (clases.isEmpty()) {
            return;
        }
        List<Object[]> conteos = em.createQuery(
                "SELECT r.clase.id, COUNT(r) FROM Reserva r " +
                        "WHERE r.estado = :estado " +
                        "GROUP BY r.clase.id",
                Object[].class
        ).setParameter("estado", EstadoReserva.CONFIRMADA).getResultList();

        Map<Long, Integer> mapa = new HashMap<>();
        for (Object[] fila : conteos) {
            mapa.put((Long) fila[0], ((Long) fila[1]).intValue());
        }
        for (ClaseDeportiva clase : clases) {
            clase.setReservasConfirmadas(mapa.getOrDefault(clase.getId(), 0));
        }
    }
}

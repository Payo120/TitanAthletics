package org.example.titanathletics.dao;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.EstadoReserva;
import org.example.titanathletics.model.Reserva;

import java.util.List;

/**
 * DAO para operaciones JPQL sobre {@link Reserva}.
 * Carga miembro, plan y clase con JOIN FETCH para evitar LazyInitializationException en las vistas.
 */
public class ReservaDAO {

    public List<Reserva> listarTodas() {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            return em.createQuery(
                    "SELECT r FROM Reserva r " +
                            "JOIN FETCH r.miembro m " +
                            "JOIN FETCH m.plan " +
                            "JOIN FETCH r.clase c " +
                            "ORDER BY c.fecha DESC, c.hora DESC, m.nombreCompleto ASC",
                    Reserva.class
            ).getResultList();
        }
    }

    public List<Reserva> buscar(String filtroTexto, EstadoReserva estado) {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            StringBuilder jpql = new StringBuilder(
                    "SELECT r FROM Reserva r " +
                            "JOIN FETCH r.miembro m " +
                            "JOIN FETCH m.plan " +
                            "JOIN FETCH r.clase c " +
                            "WHERE 1 = 1 "
            );

            boolean tieneTexto = filtroTexto != null && !filtroTexto.isBlank();
            if (tieneTexto) {
                jpql.append("AND (LOWER(m.nombreCompleto) LIKE :patron ")
                        .append("OR LOWER(m.documento) LIKE :patron ")
                        .append("OR LOWER(c.actividad) LIKE :patron ")
                        .append("OR LOWER(c.instructor) LIKE :patron) ");
            }
            if (estado != null) {
                jpql.append("AND r.estado = :estado ");
            }
            jpql.append("ORDER BY c.fecha DESC, c.hora DESC, m.nombreCompleto ASC");

            TypedQuery<Reserva> query = em.createQuery(jpql.toString(), Reserva.class);
            if (tieneTexto) {
                query.setParameter("patron", "%" + filtroTexto.trim().toLowerCase() + "%");
            }
            if (estado != null) {
                query.setParameter("estado", estado);
            }
            return query.getResultList();
        }
    }

    public List<Reserva> listarConfirmadasPorClase(Long claseId) {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            return listarConfirmadasPorClase(em, claseId);
        }
    }

    public List<Reserva> listarConfirmadasPorClase(EntityManager em, Long claseId) {
        return em.createQuery(
                        "SELECT r FROM Reserva r " +
                                "JOIN FETCH r.miembro m " +
                                "JOIN FETCH m.plan " +
                                "JOIN FETCH r.clase c " +
                                "WHERE c.id = :claseId AND r.estado = :estado " +
                                "ORDER BY m.nombreCompleto ASC",
                        Reserva.class
                )
                .setParameter("claseId", claseId)
                .setParameter("estado", EstadoReserva.CONFIRMADA)
                .getResultList();
    }

    public Reserva buscarPorMiembroYClase(EntityManager em, Long miembroId, Long claseId) {
        List<Reserva> resultados = em.createQuery(
                        "SELECT r FROM Reserva r " +
                                "JOIN FETCH r.miembro m " +
                                "JOIN FETCH m.plan " +
                                "JOIN FETCH r.clase c " +
                                "WHERE m.id = :miembroId AND c.id = :claseId",
                        Reserva.class
                )
                .setParameter("miembroId", miembroId)
                .setParameter("claseId", claseId)
                .getResultList();
        return resultados.isEmpty() ? null : resultados.get(0);
    }

    public Reserva buscarPorIdConRelaciones(EntityManager em, Long reservaId) {
        List<Reserva> resultados = em.createQuery(
                "SELECT r FROM Reserva r " +
                        "JOIN FETCH r.miembro m " +
                        "JOIN FETCH m.plan " +
                        "JOIN FETCH r.clase c " +
                        "WHERE r.id = :id",
                Reserva.class
        ).setParameter("id", reservaId).getResultList();
        return resultados.isEmpty() ? null : resultados.get(0);
    }
}

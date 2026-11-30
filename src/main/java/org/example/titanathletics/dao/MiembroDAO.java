package org.example.titanathletics.dao;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.Miembro;

import java.util.List;

/**
 * DAO para operaciones JPQL sobre {@link Miembro}.
 * Todas las consultas cargan el plan asociado dentro del contexto con JOIN FETCH.
 */
public class MiembroDAO {

    public List<Miembro> listarTodos() {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            return em.createQuery(
                    "SELECT m FROM Miembro m JOIN FETCH m.plan ORDER BY m.nombreCompleto ASC",
                    Miembro.class
            ).getResultList();
        }
    }

    public List<Miembro> buscar(String filtro) {
        if (filtro == null || filtro.isBlank()) {
            return listarTodos();
        }
        String patron = "%" + filtro.trim().toLowerCase() + "%";
        try (EntityManager em = JPAUtil.getEntityManager()) {
            return em.createQuery(
                    "SELECT m FROM Miembro m JOIN FETCH m.plan p " +
                            "WHERE LOWER(m.nombreCompleto) LIKE :patron " +
                            "   OR LOWER(m.documento) LIKE :patron " +
                            "   OR LOWER(COALESCE(m.correo, '')) LIKE :patron " +
                            "   OR LOWER(p.nombre) LIKE :patron " +
                            "ORDER BY m.nombreCompleto ASC",
                    Miembro.class
            ).setParameter("patron", patron).getResultList();
        }
    }

    public Miembro buscarPorId(EntityManager em, Long id) {
        List<Miembro> lista = em.createQuery(
                "SELECT m FROM Miembro m JOIN FETCH m.plan WHERE m.id = :id",
                Miembro.class
        ).setParameter("id", id).getResultList();
        return lista.isEmpty() ? null : lista.get(0);
    }

    public boolean existeDocumentoDuplicado(EntityManager em, String documento, Long excluirId) {
        String jpql = "SELECT COUNT(m) FROM Miembro m WHERE LOWER(m.documento) = :documento"
                + (excluirId != null ? " AND m.id <> :excluirId" : "");
        TypedQuery<Long> query = em.createQuery(jpql, Long.class)
                .setParameter("documento", documento.trim().toLowerCase());
        if (excluirId != null) {
            query.setParameter("excluirId", excluirId);
        }
        return query.getSingleResult() > 0;
    }

    public long contarReservasAsociadas(EntityManager em, Long miembroId) {
        return em.createQuery(
                "SELECT COUNT(r) FROM Reserva r WHERE r.miembro.id = :miembroId",
                Long.class
        ).setParameter("miembroId", miembroId).getSingleResult();
    }
}

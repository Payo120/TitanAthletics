package org.example.titanathletics.dao;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.PlanMembresia;

import java.util.List;

/**
 * DAO para operaciones JPQL sobre {@link PlanMembresia}.
 */
public class PlanMembresiaDAO {

    public List<PlanMembresia> listarTodos() {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            return em.createQuery(
                    "SELECT p FROM PlanMembresia p ORDER BY p.nombre ASC",
                    PlanMembresia.class
            ).getResultList();
        }
    }

    public List<PlanMembresia> buscar(String filtro) {
        if (filtro == null || filtro.isBlank()) {
            return listarTodos();
        }
        String patron = "%" + filtro.trim().toLowerCase() + "%";
        try (EntityManager em = JPAUtil.getEntityManager()) {
            return em.createQuery(
                    "SELECT p FROM PlanMembresia p " +
                            "WHERE LOWER(p.nombre) LIKE :patron " +
                            "   OR LOWER(COALESCE(p.descripcion, '')) LIKE :patron " +
                            "ORDER BY p.nombre ASC",
                    PlanMembresia.class
            ).setParameter("patron", patron).getResultList();
        }
    }

    public PlanMembresia buscarPorId(EntityManager em, Long id) {
        return em.find(PlanMembresia.class, id);
    }

    /**
     * Busca un plan de membresía por nombre exacto (sin distinguir mayúsculas ni espacios externos).
     */
    public PlanMembresia buscarPorNombreExacto(EntityManager em, String nombre) {
        if (nombre == null || nombre.isBlank()) {
            return null;
        }
        List<PlanMembresia> lista = em.createQuery(
                "SELECT p FROM PlanMembresia p " +
                        "WHERE LOWER(TRIM(p.nombre)) = :nombre " +
                        "ORDER BY p.id ASC",
                PlanMembresia.class
        ).setParameter("nombre", nombre.trim().toLowerCase()).getResultList();
        return lista.isEmpty() ? null : lista.get(0);
    }

    public boolean existeNombreDuplicado(EntityManager em, String nombre, Long excluirId) {
        String jpql = "SELECT COUNT(p) FROM PlanMembresia p WHERE LOWER(p.nombre) = :nombre"
                + (excluirId != null ? " AND p.id <> :excluirId" : "");
        TypedQuery<Long> query = em.createQuery(jpql, Long.class)
                .setParameter("nombre", nombre.trim().toLowerCase());
        if (excluirId != null) {
            query.setParameter("excluirId", excluirId);
        }
        return query.getSingleResult() > 0;
    }

    public long contarMiembrosAsociados(EntityManager em, Long planId) {
        return em.createQuery(
                "SELECT COUNT(m) FROM Miembro m WHERE m.plan.id = :planId",
                Long.class
        ).setParameter("planId", planId).getSingleResult();
    }
}

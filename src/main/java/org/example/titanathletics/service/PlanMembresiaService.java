package org.example.titanathletics.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import org.example.titanathletics.dao.PlanMembresiaDAO;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.PlanMembresia;

import java.util.List;

/**
 * Lógica de negocio para la administración de planes de membresía.
 */
public class PlanMembresiaService {

    private final PlanMembresiaDAO planDAO = new PlanMembresiaDAO();

    public List<PlanMembresia> listarTodos() {
        return planDAO.listarTodos();
    }

    public List<PlanMembresia> buscar(String filtro) {
        return planDAO.buscar(filtro);
    }

    public PlanMembresia crear(String nombre, Integer duracionDias, String descripcion) {
        validarDatos(nombre, duracionDias);

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            if (planDAO.existeNombreDuplicado(em, nombre, null)) {
                throw new ReglaNegocioException("Ya existe un plan con el nombre \"" + nombre.trim() + "\".");
            }

            PlanMembresia plan = new PlanMembresia(
                    nombre.trim(),
                    duracionDias,
                    normalizarOpcional(descripcion)
            );
            em.persist(plan);
            tx.commit();
            return plan;
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo guardar el plan de membresía: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }

    /**
     * Edita un plan existente.
     * Regla de negocio: cambiar la duración del plan NO altera las fechas de fin ya guardadas en los miembros.
     */
    public PlanMembresia actualizar(Long id, String nombre, Integer duracionDias, String descripcion) {
        if (id == null) {
            throw new ReglaNegocioException("Seleccione un plan para actualizar.");
        }
        validarDatos(nombre, duracionDias);

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            PlanMembresia plan = planDAO.buscarPorId(em, id);
            if (plan == null) {
                throw new ReglaNegocioException("El plan seleccionado ya no existe.");
            }
            if (planDAO.existeNombreDuplicado(em, nombre, id)) {
                throw new ReglaNegocioException("Ya existe otro plan con el nombre \"" + nombre.trim() + "\".");
            }

            plan.setNombre(nombre.trim());
            plan.setDuracionDias(duracionDias);
            plan.setDescripcion(normalizarOpcional(descripcion));

            tx.commit();
            return plan;
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo actualizar el plan de membresía: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }

    public void eliminar(Long id) {
        if (id == null) {
            throw new ReglaNegocioException("Seleccione un plan para eliminar.");
        }

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            PlanMembresia plan = planDAO.buscarPorId(em, id);
            if (plan == null) {
                throw new ReglaNegocioException("El plan seleccionado ya no existe.");
            }

            long miembrosAsociados = planDAO.contarMiembrosAsociados(em, id);
            if (miembrosAsociados > 0) {
                throw new ReglaNegocioException("El plan tiene miembros asociados y no puede eliminarse.");
            }

            em.remove(plan);
            tx.commit();
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo eliminar el plan: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }

    private void validarDatos(String nombre, Integer duracionDias) {
        if (nombre == null || nombre.isBlank()) {
            throw new ReglaNegocioException("El nombre del plan es obligatorio.");
        }
        if (nombre.trim().length() > 80) {
            throw new ReglaNegocioException("El nombre del plan no debe superar los 80 caracteres.");
        }
        if (duracionDias == null || duracionDias <= 0) {
            throw new ReglaNegocioException("La duración en días debe ser un número entero mayor que cero.");
        }
    }

    private String normalizarOpcional(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        return texto.trim();
    }
}

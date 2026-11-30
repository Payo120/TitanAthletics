package org.example.titanathletics.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import org.example.titanathletics.dao.MiembroDAO;
import org.example.titanathletics.dao.PlanMembresiaDAO;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.Miembro;
import org.example.titanathletics.model.PlanMembresia;

import java.time.LocalDate;
import java.util.List;

/**
 * Lógica de negocio para el registro, vigencia y eliminación de miembros.
 */
public class MiembroService {

    private final MiembroDAO miembroDAO = new MiembroDAO();
    private final PlanMembresiaDAO planDAO = new PlanMembresiaDAO();

    /**
     * Regla de vigencia inclusiva: último día vigente = inicio + duración en días - 1.
     */
    public static LocalDate calcularFechaFin(LocalDate fechaInicio, int duracionDias) {
        if (fechaInicio == null || duracionDias <= 0) {
            throw new ReglaNegocioException("La fecha de inicio y una duración positiva son obligatorias.");
        }
        return fechaInicio.plusDays(duracionDias - 1L);
    }

    public List<Miembro> listarTodos() {
        return miembroDAO.listarTodos();
    }

    public List<Miembro> buscar(String filtro) {
        return miembroDAO.buscar(filtro);
    }

    public Miembro crear(
            String nombreCompleto,
            String documento,
            String telefono,
            String correo,
            Long planId,
            LocalDate fechaInicio
    ) {
        validarDatos(nombreCompleto, documento, planId, fechaInicio);

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            if (miembroDAO.existeDocumentoDuplicado(em, documento, null)) {
                throw new ReglaNegocioException("Ya existe un miembro registrado con ese documento.");
            }

            PlanMembresia plan = planDAO.buscarPorId(em, planId);
            if (plan == null) {
                throw new ReglaNegocioException("El plan de membresía seleccionado no existe.");
            }

            Miembro miembro = new Miembro();
            miembro.setNombreCompleto(nombreCompleto.trim());
            miembro.setDocumento(documento.trim());
            miembro.setTelefono(normalizarOpcional(telefono));
            miembro.setCorreo(normalizarOpcional(correo));
            miembro.setPlan(plan);
            miembro.setFechaInicio(fechaInicio);
            miembro.setFechaFin(calcularFechaFin(fechaInicio, plan.getDuracionDias()));

            em.persist(miembro);
            tx.commit();
            return miembro;
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo registrar el miembro: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }

    /**
     * Actualiza los datos de un miembro.
     * Solo recalcula fechaFin si cambió el plan asignado o la fecha de inicio,
     * respetando las vigencias ya guardadas cuando se edita la duración del plan.
     */
    public Miembro actualizar(
            Long id,
            String nombreCompleto,
            String documento,
            String telefono,
            String correo,
            Long planId,
            LocalDate fechaInicio
    ) {
        if (id == null) {
            throw new ReglaNegocioException("Seleccione un miembro para actualizar.");
        }
        validarDatos(nombreCompleto, documento, planId, fechaInicio);

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            Miembro miembro = miembroDAO.buscarPorId(em, id);
            if (miembro == null) {
                throw new ReglaNegocioException("El miembro seleccionado ya no existe.");
            }
            if (miembroDAO.existeDocumentoDuplicado(em, documento, id)) {
                throw new ReglaNegocioException("Ya existe otro miembro con el documento \"" + documento.trim() + "\".");
            }

            PlanMembresia planNuevo = planDAO.buscarPorId(em, planId);
            if (planNuevo == null) {
                throw new ReglaNegocioException("El plan de membresía seleccionado no existe.");
            }

            boolean cambioPlan = !miembro.getPlan().getId().equals(planNuevo.getId());
            boolean cambioInicio = !miembro.getFechaInicio().equals(fechaInicio);

            miembro.setNombreCompleto(nombreCompleto.trim());
            miembro.setDocumento(documento.trim());
            miembro.setTelefono(normalizarOpcional(telefono));
            miembro.setCorreo(normalizarOpcional(correo));
            miembro.setPlan(planNuevo);
            miembro.setFechaInicio(fechaInicio);

            if (cambioPlan || cambioInicio) {
                miembro.setFechaFin(calcularFechaFin(fechaInicio, planNuevo.getDuracionDias()));
            }

            tx.commit();
            return miembro;
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo actualizar el miembro: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }

    public void eliminar(Long id) {
        if (id == null) {
            throw new ReglaNegocioException("Seleccione un miembro para eliminar.");
        }

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            Miembro miembro = miembroDAO.buscarPorId(em, id);
            if (miembro == null) {
                throw new ReglaNegocioException("El miembro seleccionado ya no existe.");
            }

            long reservas = miembroDAO.contarReservasAsociadas(em, id);
            if (reservas > 0) {
                throw new ReglaNegocioException("El miembro tiene reservas asociadas y no puede eliminarse.");
            }

            em.remove(miembro);
            tx.commit();
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo eliminar el miembro: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }

    private void validarDatos(String nombreCompleto, String documento, Long planId, LocalDate fechaInicio) {
        if (nombreCompleto == null || nombreCompleto.isBlank()) {
            throw new ReglaNegocioException("El nombre completo del miembro es obligatorio.");
        }
        if (documento == null || documento.isBlank()) {
            throw new ReglaNegocioException("El documento de identificación es obligatorio.");
        }
        if (planId == null) {
            throw new ReglaNegocioException("Debe seleccionar un plan de membresía.");
        }
        if (fechaInicio == null) {
            throw new ReglaNegocioException("Debe indicar la fecha de inicio de la membresía.");
        }
    }

    private String normalizarOpcional(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        return texto.trim();
    }
}

package org.example.titanathletics.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import org.example.titanathletics.dao.ClaseDeportivaDAO;
import org.example.titanathletics.dao.ReservaDAO;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.EstadoAsistencia;
import org.example.titanathletics.model.EstadoReserva;
import org.example.titanathletics.model.Reserva;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Lógica de negocio para el pase de lista en clases que ya iniciaron.
 */
public class AsistenciaService {

    private final ClaseDeportivaDAO claseDAO = new ClaseDeportivaDAO();
    private final ReservaDAO reservaDAO = new ReservaDAO();

    public List<ClaseDeportiva> listarClasesIniciadas() {
        return claseDAO.listarClasesIniciadas(LocalDateTime.now());
    }

    public List<Reserva> listarInscritosConfirmados(Long claseId) {
        if (claseId == null) {
            return List.of();
        }
        return reservaDAO.listarConfirmadasPorClase(claseId);
    }

    public Reserva registrarAsistencia(Long reservaId, EstadoAsistencia estadoAsistencia) {
        return registrarAsistencia(reservaId, estadoAsistencia, LocalDateTime.now());
    }

    /**
     * Marca Presente o Ausente sobre una reserva confirmada de una clase que ya inició.
     */
    public Reserva registrarAsistencia(Long reservaId, EstadoAsistencia estadoAsistencia, LocalDateTime ahora) {
        if (reservaId == null) {
            throw new ReglaNegocioException("Seleccione una inscripción para registrar asistencia.");
        }
        if (estadoAsistencia != EstadoAsistencia.PRESENTE && estadoAsistencia != EstadoAsistencia.AUSENTE) {
            throw new ReglaNegocioException("La asistencia debe marcarse como Presente o Ausente.");
        }

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            Reserva reserva = reservaDAO.buscarPorIdConRelaciones(em, reservaId);
            if (reserva == null) {
                throw new ReglaNegocioException("La reserva seleccionada ya no existe.");
            }
            if (reserva.getEstado() != EstadoReserva.CONFIRMADA) {
                throw new ReglaNegocioException("Solo se puede registrar asistencia en reservas confirmadas.");
            }
            if (!reserva.getClase().yaInicio(ahora)) {
                throw new ReglaNegocioException("Solo se puede registrar asistencia en clases que ya iniciaron.");
            }

            reserva.setAsistencia(estadoAsistencia);
            tx.commit();
            return reserva;
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo guardar la asistencia: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }
}

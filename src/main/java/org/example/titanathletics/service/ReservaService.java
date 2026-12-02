package org.example.titanathletics.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import org.example.titanathletics.dao.ClaseDeportivaDAO;
import org.example.titanathletics.dao.MiembroDAO;
import org.example.titanathletics.dao.ReservaDAO;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.EstadoAsistencia;
import org.example.titanathletics.model.EstadoReserva;
import org.example.titanathletics.model.Miembro;
import org.example.titanathletics.model.Reserva;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Lógica de negocio para confirmar y cancelar reservas controlando cupo con bloqueo pesimista JPA.
 */
public class ReservaService {

    private static final DateTimeFormatter FMT_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ReservaDAO reservaDAO = new ReservaDAO();
    private final ClaseDeportivaDAO claseDAO = new ClaseDeportivaDAO();
    private final MiembroDAO miembroDAO = new MiembroDAO();

    public List<Reserva> listarTodas() {
        return reservaDAO.listarTodas();
    }

    public List<Reserva> buscar(String filtroTexto, EstadoReserva estado) {
        return reservaDAO.buscar(filtroTexto, estado);
    }

    public Reserva confirmarReserva(Long miembroId, Long claseId) {
        return confirmarReserva(miembroId, claseId, LocalDateTime.now());
    }

    /**
     * Registra o reactiva una reserva dentro de una sola transacción:
     * 1. Bloquea la fila de la clase (PESSIMISTIC_WRITE) antes de comprobar el cupo.
     * 2. Verifica que la clase aún no haya iniciado.
     * 3. Verifica que la membresía cubra tanto el día de reserva como el día de la clase.
     * 4. Impide duplicar una reserva confirmada y valida que exista cupo disponible.
     * 5. Si existía una reserva cancelada del mismo miembro en esa clase, la reactiva con asistencia PENDIENTE.
     */
    public Reserva confirmarReserva(Long miembroId, Long claseId, LocalDateTime ahora) {
        if (miembroId == null) {
            throw new ReglaNegocioException("Debe seleccionar un miembro.");
        }
        if (claseId == null) {
            throw new ReglaNegocioException("Debe seleccionar una clase deportiva.");
        }

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            Reserva resultado = confirmarReservaEnTransaccion(em, miembroId, claseId, ahora);
            tx.commit();
            return resultado;
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo confirmar la reserva: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }

    /**
     * Ejecuta todas las validaciones y el bloqueo pesimista de confirmación dentro de una
     * transacción JPA ya iniciada por el llamador. Permite reutilizar exactamente las mismas
     * reglas desde reservas manuales y desde la sincronización de solicitudes por QR.
     */
    public Reserva confirmarReservaEnTransaccion(EntityManager em, Long miembroId, Long claseId, LocalDateTime ahora) {
        if (miembroId == null) {
            throw new ReglaNegocioException("Debe seleccionar un miembro.");
        }
        if (claseId == null) {
            throw new ReglaNegocioException("Debe seleccionar una clase deportiva.");
        }

        // Bloqueo pesimista sobre la clase para impedir que dos ventanas o solicitudes tomen el último cupo al mismo tiempo.
        ClaseDeportiva clase = claseDAO.buscarPorIdConBloqueo(em, claseId);
        if (clase == null) {
            throw new ReglaNegocioException("La clase seleccionada ya no existe.");
        }

        Miembro miembro = miembroDAO.buscarPorId(em, miembroId);
        if (miembro == null) {
            throw new ReglaNegocioException("El miembro seleccionado ya no existe.");
        }

        if (clase.yaInicio(ahora)) {
            throw new ReglaNegocioException("Solo se puede reservar antes del inicio de la clase.");
        }

        LocalDate hoy = ahora.toLocalDate();
        if (!miembro.estaVigenteEn(hoy)) {
            if (hoy.isBefore(miembro.getFechaInicio())) {
                throw new ReglaNegocioException(
                        "La membresía del miembro todavía no está vigente (inicia el "
                                + miembro.getFechaInicio().format(FMT_FECHA) + ")."
                );
            }
            throw new ReglaNegocioException(
                    "La membresía del miembro está vencida (finalizó el "
                            + miembro.getFechaFin().format(FMT_FECHA) + ")."
            );
        }

        if (!miembro.estaVigenteEn(clase.getFecha())) {
            throw new ReglaNegocioException(
                    "La membresía del miembro no cubre el día de la clase ("
                            + clase.getFecha().format(FMT_FECHA) + ")."
            );
        }

        Reserva existente = reservaDAO.buscarPorMiembroYClase(em, miembroId, claseId);
        if (existente != null && existente.getEstado() == EstadoReserva.CONFIRMADA) {
            throw new ReglaNegocioException("El miembro ya tiene una reserva confirmada para esta clase.");
        }

        long confirmadas = claseDAO.contarReservasConfirmadas(em, claseId);
        if (confirmadas >= clase.getCupoMaximo()) {
            throw new ReglaNegocioException("La clase ya está llena.");
        }

        Reserva resultado;
        if (existente != null) {
            // Reactivación tras cancelación: se conserva el mismo registro y se reinicia la asistencia.
            existente.setEstado(EstadoReserva.CONFIRMADA);
            existente.setAsistencia(EstadoAsistencia.PENDIENTE);
            resultado = existente;
        } else {
            Reserva nueva = new Reserva();
            nueva.setMiembro(miembro);
            nueva.setClase(clase);
            nueva.setFechaRegistro(ahora);
            nueva.setEstado(EstadoReserva.CONFIRMADA);
            nueva.setAsistencia(EstadoAsistencia.PENDIENTE);
            em.persist(nueva);
            resultado = nueva;
        }
        return resultado;
    }

    public Reserva cancelarReserva(Long reservaId) {
        return cancelarReserva(reservaId, LocalDateTime.now());
    }

    /**
     * Cancela una reserva confirmada bloqueando primero la fila de la clase para proteger el cupo concurrente.
     */
    public Reserva cancelarReserva(Long reservaId, LocalDateTime ahora) {
        if (reservaId == null) {
            throw new ReglaNegocioException("Seleccione una reserva para cancelar.");
        }

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();

            Reserva reserva = reservaDAO.buscarPorIdConRelaciones(em, reservaId);
            if (reserva == null) {
                throw new ReglaNegocioException("La reserva seleccionada ya no existe.");
            }

            // Se usa el mismo bloqueo sobre la clase al cancelar para evitar carreras con nuevas reservas o cambios de cupo.
            ClaseDeportiva claseBloqueada = claseDAO.buscarPorIdConBloqueo(em, reserva.getClase().getId());
            if (claseBloqueada == null) {
                throw new ReglaNegocioException("La clase asociada ya no existe.");
            }

            if (reserva.getEstado() == EstadoReserva.CANCELADA) {
                throw new ReglaNegocioException("La reserva ya se encuentra cancelada.");
            }

            if (claseBloqueada.yaInicio(ahora)) {
                throw new ReglaNegocioException("Solo se puede cancelar una reserva antes del inicio de la clase.");
            }

            reserva.setEstado(EstadoReserva.CANCELADA);
            reserva.setAsistencia(EstadoAsistencia.PENDIENTE);

            tx.commit();
            return reserva;
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo cancelar la reserva: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }
}

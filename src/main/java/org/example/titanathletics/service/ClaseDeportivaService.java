package org.example.titanathletics.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import org.example.titanathletics.dao.ClaseDeportivaDAO;
import org.example.titanathletics.dao.ReservaDAO;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.ClaseDeportiva;
import org.example.titanathletics.model.Reserva;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Lógica de negocio para programar, editar, reprogramar y eliminar clases deportivas.
 */
public class ClaseDeportivaService {

    private static final DateTimeFormatter FMT_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ClaseDeportivaDAO claseDAO = new ClaseDeportivaDAO();
    private final ReservaDAO reservaDAO = new ReservaDAO();

    public List<ClaseDeportiva> listarTodas() {
        return claseDAO.listarTodasConCupo();
    }

    public List<ClaseDeportiva> buscar(String filtro) {
        return claseDAO.buscarConCupo(filtro);
    }

    public List<ClaseDeportiva> listarClasesFuturas() {
        return claseDAO.listarClasesFuturas(LocalDateTime.now());
    }

    public List<ClaseDeportiva> listarClasesIniciadas() {
        return claseDAO.listarClasesIniciadas(LocalDateTime.now());
    }

    public ClaseDeportiva crear(
            String actividad,
            String instructor,
            LocalDate fecha,
            LocalTime hora,
            Integer cupoMaximo
    ) {
        validarDatosBasicos(actividad, instructor, fecha, hora, cupoMaximo);

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            ClaseDeportiva clase = new ClaseDeportiva();
            clase.setActividad(actividad.trim());
            clase.setInstructor(instructor.trim());
            clase.setFecha(fecha);
            clase.setHora(hora);
            clase.setCupoMaximo(cupoMaximo);
            em.persist(clase);
            tx.commit();
            return clase;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo programar la clase deportiva: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }

    public ClaseDeportiva actualizar(
            Long id,
            String actividad,
            String instructor,
            LocalDate fecha,
            LocalTime hora,
            Integer cupoMaximo
    ) {
        return actualizar(id, actividad, instructor, fecha, hora, cupoMaximo, LocalDateTime.now());
    }

    /**
     * Edita una clase dentro de una transacción con bloqueo pesimista (PESSIMISTIC_WRITE):
     * - Impide cambiar la fecha u hora si la clase ya inició.
     * - Impide reducir el cupo por debajo de las reservas confirmadas.
     * - Al reprogramar una clase futura con reservas confirmadas, valida que cada inscrito siga vigente en la nueva fecha.
     */
    public ClaseDeportiva actualizar(
            Long id,
            String actividad,
            String instructor,
            LocalDate fecha,
            LocalTime hora,
            Integer cupoMaximo,
            LocalDateTime ahora
    ) {
        if (id == null) {
            throw new ReglaNegocioException("Seleccione una clase para actualizar.");
        }
        validarDatosBasicos(actividad, instructor, fecha, hora, cupoMaximo);

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            // Bloquea la fila de la clase para coordinar cambios de cupo/horario con reservas concurrentes.
            ClaseDeportiva clase = claseDAO.buscarPorIdConBloqueo(em, id);
            if (clase == null) {
                throw new ReglaNegocioException("La clase seleccionada ya no existe.");
            }

            boolean yaInicio = clase.yaInicio(ahora);
            boolean cambioFechaOHora = !clase.getFecha().equals(fecha) || !clase.getHora().equals(hora);

            if (yaInicio && cambioFechaOHora) {
                throw new ReglaNegocioException(
                        "No se puede cambiar la fecha ni la hora de una clase que ya inició."
                );
            }

            long confirmadas = claseDAO.contarReservasConfirmadas(em, id);
            if (cupoMaximo < confirmadas) {
                throw new ReglaNegocioException(
                        "No se puede reducir el cupo máximo por debajo de las reservas confirmadas (" + confirmadas + ")."
                );
            }

            if (!yaInicio && cambioFechaOHora) {
                LocalDateTime nuevoInicio = LocalDateTime.of(fecha, hora);
                if (!nuevoInicio.isAfter(ahora)) {
                    throw new ReglaNegocioException(
                            "Al reprogramar una clase pendiente, la nueva fecha y hora deben ser futuras."
                    );
                }

                // Revalida la vigencia de todos los miembros con reserva confirmada para la nueva fecha.
                List<Reserva> reservasConfirmadas = reservaDAO.listarConfirmadasPorClase(em, id);
                List<String> sinVigencia = new ArrayList<>();
                for (Reserva reserva : reservasConfirmadas) {
                    if (!reserva.getMiembro().estaVigenteEn(fecha)) {
                        sinVigencia.add(reserva.getMiembro().getNombreCompleto());
                    }
                }
                if (!sinVigencia.isEmpty()) {
                    throw new ReglaNegocioException(
                            "No se puede reprogramar la clase al " + fecha.format(FMT_FECHA)
                                    + " porque la membresía no cubre esa fecha para: "
                                    + String.join(", ", sinVigencia) + "."
                    );
                }
            }

            clase.setActividad(actividad.trim());
            clase.setInstructor(instructor.trim());
            clase.setFecha(fecha);
            clase.setHora(hora);
            clase.setCupoMaximo(cupoMaximo);
            clase.setReservasConfirmadas((int) confirmadas);

            tx.commit();
            return clase;
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo actualizar la clase: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }

    public void eliminar(Long id) {
        if (id == null) {
            throw new ReglaNegocioException("Seleccione una clase para eliminar.");
        }

        EntityManager em = JPAUtil.getEntityManager();
        EntityTransaction tx = em.getTransaction();
        try {
            tx.begin();
            ClaseDeportiva clase = claseDAO.buscarPorIdConBloqueo(em, id);
            if (clase == null) {
                throw new ReglaNegocioException("La clase seleccionada ya no existe.");
            }

            long reservas = claseDAO.contarReservasTotales(em, id);
            if (reservas > 0) {
                throw new ReglaNegocioException("La clase tiene reservas asociadas y no puede eliminarse.");
            }

            em.remove(clase);
            tx.commit();
        } catch (ReglaNegocioException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw ex;
        } catch (RuntimeException ex) {
            JPAUtil.rollbackSeguro(tx);
            throw new ReglaNegocioException("No se pudo eliminar la clase: " + ex.getMessage(), ex);
        } finally {
            em.close();
        }
    }

    private void validarDatosBasicos(
            String actividad,
            String instructor,
            LocalDate fecha,
            LocalTime hora,
            Integer cupoMaximo
    ) {
        if (actividad == null || actividad.isBlank()) {
            throw new ReglaNegocioException("El nombre de la actividad es obligatorio.");
        }
        if (instructor == null || instructor.isBlank()) {
            throw new ReglaNegocioException("El nombre del instructor es obligatorio.");
        }
        if (fecha == null) {
            throw new ReglaNegocioException("Debe seleccionar la fecha de la clase.");
        }
        if (hora == null) {
            throw new ReglaNegocioException("Debe indicar una hora válida en formato HH:mm.");
        }
        if (cupoMaximo == null || cupoMaximo <= 0) {
            throw new ReglaNegocioException("El cupo máximo debe ser mayor que cero.");
        }
    }
}

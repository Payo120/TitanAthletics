package org.example.titanathletics.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Entidad que representa una clase deportiva programada en el centro.
 */
@Entity
@Table(name = "clase_deportiva")
public class ClaseDeportiva {

    private static final DateTimeFormatter FMT_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FMT_HORA = DateTimeFormatter.ofPattern("HH:mm");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actividad", nullable = false, length = 100)
    private String actividad;

    @Column(name = "instructor", nullable = false, length = 100)
    private String instructor;

    @Column(name = "fecha", nullable = false)
    private LocalDate fecha;

    @Column(name = "hora", nullable = false)
    private LocalTime hora;

    @Column(name = "cupo_maximo", nullable = false)
    private Integer cupoMaximo;

    /**
     * Campo calculado desde JPQL (solo reservas CONFIRMADA) para mostrarse en tablas y combos.
     */
    @Transient
    private int reservasConfirmadas;

    public ClaseDeportiva() {
    }

    public LocalDateTime getFechaHoraInicio() {
        if (fecha == null || hora == null) {
            return null;
        }
        return LocalDateTime.of(fecha, hora);
    }

    /**
     * Una clase se considera iniciada cuando el momento actual es igual o posterior a su fecha y hora.
     */
    public boolean yaInicio(LocalDateTime referencia) {
        LocalDateTime inicio = getFechaHoraInicio();
        return inicio != null && !inicio.isAfter(referencia);
    }

    public int getCupoDisponible() {
        if (cupoMaximo == null) {
            return 0;
        }
        return Math.max(0, cupoMaximo - reservasConfirmadas);
    }

    public String getFechaFormateada() {
        return fecha != null ? fecha.format(FMT_FECHA) : "";
    }

    public String getHoraFormateada() {
        return hora != null ? hora.format(FMT_HORA) : "";
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getActividad() {
        return actividad;
    }

    public void setActividad(String actividad) {
        this.actividad = actividad;
    }

    public String getInstructor() {
        return instructor;
    }

    public void setInstructor(String instructor) {
        this.instructor = instructor;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    public void setFecha(LocalDate fecha) {
        this.fecha = fecha;
    }

    public LocalTime getHora() {
        return hora;
    }

    public void setHora(LocalTime hora) {
        this.hora = hora;
    }

    public Integer getCupoMaximo() {
        return cupoMaximo;
    }

    public void setCupoMaximo(Integer cupoMaximo) {
        this.cupoMaximo = cupoMaximo;
    }

    public int getReservasConfirmadas() {
        return reservasConfirmadas;
    }

    public void setReservasConfirmadas(int reservasConfirmadas) {
        this.reservasConfirmadas = reservasConfirmadas;
    }

    @Override
    public String toString() {
        return actividad + " — " + getFechaFormateada() + " " + getHoraFormateada()
                + " (" + instructor + ")";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ClaseDeportiva that)) return false;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

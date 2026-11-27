package org.example.titanathletics.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/**
 * Entidad que vincula a un miembro con una clase deportiva, su estado de reserva y su asistencia.
 */
@Entity
@Table(
        name = "reserva",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_reserva_miembro_clase",
                columnNames = {"miembro_id", "clase_id"}
        )
)
public class Reserva {

    private static final DateTimeFormatter FMT_REGISTRO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "miembro_id", nullable = false)
    private Miembro miembro;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "clase_id", nullable = false)
    private ClaseDeportiva clase;

    @Column(name = "fecha_registro", nullable = false)
    private LocalDateTime fechaRegistro;

    @Enumerated(EnumType.STRING)
    @Column(name = "estado", nullable = false, length = 20)
    private EstadoReserva estado;

    @Enumerated(EnumType.STRING)
    @Column(name = "asistencia", nullable = false, length = 20)
    private EstadoAsistencia asistencia;

    public Reserva() {
    }

    public String getFechaRegistroFormateada() {
        return fechaRegistro != null ? fechaRegistro.format(FMT_REGISTRO) : "";
    }

    public String getNombreMiembro() {
        return miembro != null ? miembro.getNombreCompleto() : "";
    }

    public String getDocumentoMiembro() {
        return miembro != null ? miembro.getDocumento() : "";
    }

    public String getActividadClase() {
        return clase != null ? clase.getActividad() : "";
    }

    public String getFechaClaseFormateada() {
        return clase != null ? clase.getFechaFormateada() : "";
    }

    public String getHoraClaseFormateada() {
        return clase != null ? clase.getHoraFormateada() : "";
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Miembro getMiembro() {
        return miembro;
    }

    public void setMiembro(Miembro miembro) {
        this.miembro = miembro;
    }

    public ClaseDeportiva getClase() {
        return clase;
    }

    public void setClase(ClaseDeportiva clase) {
        this.clase = clase;
    }

    public LocalDateTime getFechaRegistro() {
        return fechaRegistro;
    }

    public void setFechaRegistro(LocalDateTime fechaRegistro) {
        this.fechaRegistro = fechaRegistro;
    }

    public EstadoReserva getEstado() {
        return estado;
    }

    public void setEstado(EstadoReserva estado) {
        this.estado = estado;
    }

    public EstadoAsistencia getAsistencia() {
        return asistencia;
    }

    public void setAsistencia(EstadoAsistencia asistencia) {
        this.asistencia = asistencia;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Reserva that)) return false;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

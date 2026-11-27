package org.example.titanathletics.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Entidad que representa a un miembro inscrito en Titan Athletics y la vigencia de su plan.
 */
@Entity
@Table(name = "miembro")
public class Miembro {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nombre_completo", nullable = false, length = 120)
    private String nombreCompleto;

    @Column(name = "documento", nullable = false, unique = true, length = 40)
    private String documento;

    @Column(name = "telefono", length = 25)
    private String telefono;

    @Column(name = "correo", length = 120)
    private String correo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private PlanMembresia plan;

    @Column(name = "fecha_inicio", nullable = false)
    private LocalDate fechaInicio;

    @Column(name = "fecha_fin", nullable = false)
    private LocalDate fechaFin;

    public Miembro() {
    }

    /**
     * Regla de vigencia inclusiva: inicio y fin se incluyen.
     * Antes de fechaInicio la membresía todavía no está vigente.
     */
    public boolean estaVigenteEn(LocalDate fecha) {
        if (fecha == null || fechaInicio == null || fechaFin == null) {
            return false;
        }
        return !fecha.isBefore(fechaInicio) && !fecha.isAfter(fechaFin);
    }

    /**
     * Devuelve el estado legible de la membresía respecto a una fecha de referencia.
     */
    public String getEstadoEn(LocalDate fecha) {
        if (fecha == null || fechaInicio == null || fechaFin == null) {
            return "Sin vigencia";
        }
        if (fecha.isBefore(fechaInicio)) {
            return "No iniciada";
        }
        if (fecha.isAfter(fechaFin)) {
            return "Vencido";
        }
        return "Vigente";
    }

    public String getEstadoActual() {
        return getEstadoEn(LocalDate.now());
    }

    public String getNombrePlan() {
        return plan != null ? plan.getNombre() : "";
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNombreCompleto() {
        return nombreCompleto;
    }

    public void setNombreCompleto(String nombreCompleto) {
        this.nombreCompleto = nombreCompleto;
    }

    public String getDocumento() {
        return documento;
    }

    public void setDocumento(String documento) {
        this.documento = documento;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    public String getCorreo() {
        return correo;
    }

    public void setCorreo(String correo) {
        this.correo = correo;
    }

    public PlanMembresia getPlan() {
        return plan;
    }

    public void setPlan(PlanMembresia plan) {
        this.plan = plan;
    }

    public LocalDate getFechaInicio() {
        return fechaInicio;
    }

    public void setFechaInicio(LocalDate fechaInicio) {
        this.fechaInicio = fechaInicio;
    }

    public LocalDate getFechaFin() {
        return fechaFin;
    }

    public void setFechaFin(LocalDate fechaFin) {
        this.fechaFin = fechaFin;
    }

    @Override
    public String toString() {
        return nombreCompleto + " (" + documento + ")";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Miembro that)) return false;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

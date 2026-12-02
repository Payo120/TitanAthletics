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
import java.util.Objects;

/**
 * Registro persistente de cada respuesta de Google Forms ya procesada.
 * La restricción única (form_id, response_id) garantiza idempotencia incluso tras reiniciar
 * la aplicación o después de cancelar manualmente una reserva confirmada.
 */
@Entity
@Table(
        name = "solicitud_reserva_qr",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_solicitud_qr_form_response",
                columnNames = {"form_id", "response_id"}
        )
)
public class SolicitudReservaQr {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "form_id", nullable = false, length = 120)
    private String formId;

    @Column(name = "response_id", nullable = false, length = 120)
    private String responseId;

    @Column(name = "correo_solicitante", length = 120)
    private String correoSolicitante;

    @Column(name = "clase_id_solicitada")
    private Long claseIdSolicitada;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "miembro_id")
    private Miembro miembro;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reserva_id")
    private Reserva reserva;

    @Column(name = "fecha_envio")
    private LocalDateTime fechaEnvio;

    @Column(name = "fecha_procesamiento", nullable = false)
    private LocalDateTime fechaProcesamiento;

    @Enumerated(EnumType.STRING)
    @Column(name = "resultado", nullable = false, length = 25)
    private ResultadoSolicitudQr resultado;

    @Column(name = "detalle", length = 300)
    private String detalle;

    public SolicitudReservaQr() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getFormId() {
        return formId;
    }

    public void setFormId(String formId) {
        this.formId = formId;
    }

    public String getResponseId() {
        return responseId;
    }

    public void setResponseId(String responseId) {
        this.responseId = responseId;
    }

    public String getCorreoSolicitante() {
        return correoSolicitante;
    }

    public void setCorreoSolicitante(String correoSolicitante) {
        this.correoSolicitante = correoSolicitante;
    }

    public Long getClaseIdSolicitada() {
        return claseIdSolicitada;
    }

    public void setClaseIdSolicitada(Long claseIdSolicitada) {
        this.claseIdSolicitada = claseIdSolicitada;
    }

    public Miembro getMiembro() {
        return miembro;
    }

    public void setMiembro(Miembro miembro) {
        this.miembro = miembro;
    }

    public Reserva getReserva() {
        return reserva;
    }

    public void setReserva(Reserva reserva) {
        this.reserva = reserva;
    }

    public LocalDateTime getFechaEnvio() {
        return fechaEnvio;
    }

    public void setFechaEnvio(LocalDateTime fechaEnvio) {
        this.fechaEnvio = fechaEnvio;
    }

    public LocalDateTime getFechaProcesamiento() {
        return fechaProcesamiento;
    }

    public void setFechaProcesamiento(LocalDateTime fechaProcesamiento) {
        this.fechaProcesamiento = fechaProcesamiento;
    }

    public ResultadoSolicitudQr getResultado() {
        return resultado;
    }

    public void setResultado(ResultadoSolicitudQr resultado) {
        this.resultado = resultado;
    }

    public String getDetalle() {
        return detalle;
    }

    public void setDetalle(String detalle) {
        this.detalle = detalle;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SolicitudReservaQr that)) return false;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

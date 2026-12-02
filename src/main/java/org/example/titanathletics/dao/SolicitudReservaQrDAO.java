package org.example.titanathletics.dao;

import jakarta.persistence.EntityManager;
import org.example.titanathletics.database.JPAUtil;
import org.example.titanathletics.model.SolicitudReservaQr;

import java.util.List;

/**
 * DAO para consultar y registrar respuestas de Google Forms ya procesadas.
 */
public class SolicitudReservaQrDAO {

    public boolean existePorFormularioYRespuesta(EntityManager em, String formId, String responseId) {
        Long cantidad = em.createQuery(
                        "SELECT COUNT(s) FROM SolicitudReservaQr s " +
                                "WHERE s.formId = :formId AND s.responseId = :responseId",
                        Long.class
                )
                .setParameter("formId", formId)
                .setParameter("responseId", responseId)
                .getSingleResult();
        return cantidad != null && cantidad > 0;
    }

    public SolicitudReservaQr buscarPorFormularioYRespuesta(String formId, String responseId) {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            List<SolicitudReservaQr> lista = em.createQuery(
                            "SELECT s FROM SolicitudReservaQr s " +
                                    "WHERE s.formId = :formId AND s.responseId = :responseId",
                            SolicitudReservaQr.class
                    )
                    .setParameter("formId", formId)
                    .setParameter("responseId", responseId)
                    .getResultList();
            return lista.isEmpty() ? null : lista.get(0);
        }
    }

    public List<SolicitudReservaQr> listarPorFormulario(String formId) {
        try (EntityManager em = JPAUtil.getEntityManager()) {
            return em.createQuery(
                            "SELECT s FROM SolicitudReservaQr s " +
                                    "WHERE s.formId = :formId " +
                                    "ORDER BY s.fechaProcesamiento DESC, s.id DESC",
                            SolicitudReservaQr.class
                    )
                    .setParameter("formId", formId)
                    .getResultList();
        }
    }
}

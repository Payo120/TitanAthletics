package org.example.titanathletics.database;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.Persistence;

import java.util.HashMap;
import java.util.Map;

/**
 * Administra una única instancia de {@link EntityManagerFactory} para toda la aplicación
 * y entrega un {@link EntityManager} independiente por cada operación o transacción.
 */
public final class JPAUtil {

    public static final String PERSISTENCE_UNIT = "TitanAthleticsPU";

    private static EntityManagerFactory emf;

    private JPAUtil() {
    }

    /**
     * Obtiene o inicializa el EntityManagerFactory leyendo DB_URL, DB_USER y DB_PASSWORD
     * desde variables de entorno (o propiedades del sistema en ejecución de pruebas).
     */
    public static synchronized EntityManagerFactory getEntityManagerFactory() {
        if (emf == null || !emf.isOpen()) {
            emf = Persistence.createEntityManagerFactory(PERSISTENCE_UNIT, construirPropiedadesConexion());
        }
        return emf;
    }

    /**
     * Permite configurar parámetros explícitos en pruebas automatizadas sin tocar la base principal.
     */
    public static synchronized void inicializarConPropiedades(Map<String, Object> propiedades) {
        cerrar();
        emf = Persistence.createEntityManagerFactory(
                PERSISTENCE_UNIT,
                propiedades != null ? propiedades : Map.of()
        );
    }

    /**
     * Crea un EntityManager nuevo para una operación o transacción puntual.
     * Debe cerrarse en un bloque finally o try-with-resources.
     */
    public static EntityManager getEntityManager() {
        return getEntityManagerFactory().createEntityManager();
    }

    /**
     * Cierra la fábrica de EntityManager al salir de la aplicación.
     */
    public static synchronized void cerrar() {
        if (emf != null && emf.isOpen()) {
            emf.close();
        }
        emf = null;
    }

    /**
     * Ejecuta rollback de forma segura si la transacción sigue activa tras una excepción.
     */
    public static void rollbackSeguro(EntityTransaction tx) {
        if (tx != null && tx.isActive()) {
            try {
                tx.rollback();
            } catch (RuntimeException ignored) {
                // Evita ocultar la excepción original que ocasionó el fallo.
            }
        }
    }

    private static Map<String, Object> construirPropiedadesConexion() {
        Map<String, Object> props = new HashMap<>();

        String url = leerConfiguracion("DB_URL");
        String user = leerConfiguracion("DB_USER");
        String password = leerConfiguracion("DB_PASSWORD");

        if (url != null) {
            props.put("jakarta.persistence.jdbc.url", url);
        }
        if (user != null) {
            props.put("jakarta.persistence.jdbc.user", user);
        }
        if (password != null) {
            props.put("jakarta.persistence.jdbc.password", password);
        }

        return props;
    }

    private static String leerConfiguracion(String clave) {
        String propiedadSistema = System.getProperty(clave);
        if (propiedadSistema != null && !propiedadSistema.isBlank()) {
            return propiedadSistema.trim();
        }
        String variableEntorno = System.getenv(clave);
        if (variableEntorno != null && !variableEntorno.isBlank()) {
            return variableEntorno.trim();
        }
        return null;
    }
}

package org.example.titanathletics.integracion;

import org.example.titanathletics.model.ClaseDeportiva;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Carga la configuración local de Google Forms (enlace prerrellenado, IDs de preguntas y rutas OAuth)
 * desde {@code config/google-forms.local.properties} (o la ruta indicada en {@code GOOGLE_FORMS_CONFIG}).
 */
public class ConfiguracionGoogleForms {

    public static final String RUTA_POR_DEFECTO = "config/google-forms.local.properties";
    public static final String MARCADOR_CLASE_ID = "{claseId}";
    public static final String MARCADOR_CLASE_DETALLE = "{claseDetalle}";

    private final Path rutaArchivo;
    private final boolean archivoEncontrado;
    private final String formId;
    private final String urlPlantilla;
    private final String questionIdClaseId;
    private final String questionIdClaseDetalle;
    private final Path rutaCredencialesOAuth;
    private final Path rutaTokenOAuth;

    public ConfiguracionGoogleForms(
            Path rutaArchivo,
            boolean archivoEncontrado,
            String formId,
            String urlPlantilla,
            String questionIdClaseId,
            String questionIdClaseDetalle,
            Path rutaCredencialesOAuth,
            Path rutaTokenOAuth
    ) {
        this.rutaArchivo = rutaArchivo;
        this.archivoEncontrado = archivoEncontrado;
        this.formId = limpiar(formId);
        this.urlPlantilla = limpiar(urlPlantilla);
        this.questionIdClaseId = limpiar(questionIdClaseId);
        this.questionIdClaseDetalle = limpiar(questionIdClaseDetalle);
        this.rutaCredencialesOAuth = rutaCredencialesOAuth;
        this.rutaTokenOAuth = rutaTokenOAuth;
    }

    /**
     * Carga la configuración desde la ruta definida en GOOGLE_FORMS_CONFIG o la ruta local por defecto.
     */
    public static ConfiguracionGoogleForms cargar() {
        Path ruta = resolverRutaConfig();
        return cargarDesde(ruta);
    }

    public static ConfiguracionGoogleForms cargarDesde(Path ruta) {
        if (ruta == null || !Files.exists(ruta)) {
            return new ConfiguracionGoogleForms(
                    ruta != null ? ruta : Path.of(RUTA_POR_DEFECTO),
                    false,
                    null,
                    null,
                    null,
                    null,
                    Path.of("config/google-oauth-credentials.local.json"),
                    Path.of("config/google-oauth-token.local.json")
            );
        }

        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(ruta);
             InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo leer el archivo de configuración " + ruta + ": " + ex.getMessage(), ex);
        }

        String credPath = props.getProperty("google.oauth.credentials.path", "config/google-oauth-credentials.local.json").trim();
        String tokenPath = props.getProperty("google.oauth.token.path", "config/google-oauth-token.local.json").trim();

        return new ConfiguracionGoogleForms(
                ruta,
                true,
                props.getProperty("google.form.id"),
                props.getProperty("google.form.url.plantilla"),
                props.getProperty("google.form.question.claseId"),
                props.getProperty("google.form.question.claseDetalle"),
                Path.of(credPath),
                Path.of(tokenPath)
        );
    }

    public static Path resolverRutaConfig() {
        String propSistema = System.getProperty("GOOGLE_FORMS_CONFIG");
        if (propSistema != null && !propSistema.isBlank()) {
            return Path.of(propSistema.trim());
        }
        String variableEntorno = System.getenv("GOOGLE_FORMS_CONFIG");
        if (variableEntorno != null && !variableEntorno.isBlank()) {
            return Path.of(variableEntorno.trim());
        }
        return Path.of(RUTA_POR_DEFECTO);
    }

    /**
     * Valida que la plantilla del enlace prerrellenado esté lista para generar códigos QR.
     */
    public void validarParaQr() {
        if (!archivoEncontrado) {
            throw new IllegalStateException(
                    "Falta el archivo de configuración local '" + rutaArchivo + "'.\n\n"
                            + "Copie 'config/google-forms.example.properties' como '" + RUTA_POR_DEFECTO
                            + "' y coloque su enlace prerrellenado de Google Forms (consulte el README)."
            );
        }
        if (esValorFaltante(urlPlantilla)) {
            throw new IllegalStateException(
                    "Configure 'google.form.url.plantilla' en '" + rutaArchivo
                            + "' con el enlace prerrellenado de su Google Form."
            );
        }
        if (!urlPlantilla.startsWith("https://")) {
            throw new IllegalStateException(
                    "La propiedad 'google.form.url.plantilla' debe comenzar con https://."
            );
        }
        if (!urlPlantilla.contains(MARCADOR_CLASE_ID) || !urlPlantilla.contains(MARCADOR_CLASE_DETALLE)) {
            throw new IllegalStateException(
                    "La plantilla del formulario debe incluir los marcadores "
                            + MARCADOR_CLASE_ID + " y " + MARCADOR_CLASE_DETALLE + "."
            );
        }
    }

    /**
     * Valida que los datos necesarios para consultar Google Forms API estén completos.
     */
    public void validarParaSincronizar() {
        if (!archivoEncontrado) {
            throw new IllegalStateException(
                    "Falta el archivo '" + rutaArchivo + "' para sincronizar solicitudes de Google Forms."
            );
        }
        if (esValorFaltante(formId)) {
            throw new IllegalStateException(
                    "Configure 'google.form.id' en '" + rutaArchivo + "' con el ID editable del Google Form."
            );
        }
        if (esValorFaltante(questionIdClaseId)) {
            throw new IllegalStateException(
                    "Configure 'google.form.question.claseId' en '" + rutaArchivo
                            + "' con el questionId que devuelve Google Forms API."
            );
        }
        if (rutaCredencialesOAuth == null || !Files.exists(rutaCredencialesOAuth)) {
            throw new IllegalStateException(
                    "No se encontró el archivo de credenciales OAuth de escritorio en '"
                            + rutaCredencialesOAuth + "'. Descárguelo desde Google Cloud Console (consulte el README)."
            );
        }
    }

    public boolean estaListaParaSincronizar() {
        return archivoEncontrado
                && !esValorFaltante(formId)
                && !esValorFaltante(questionIdClaseId)
                && rutaCredencialesOAuth != null
                && Files.exists(rutaCredencialesOAuth);
    }

    /**
     * Construye la descripción legible de la clase (actividad, fecha y hora) para prerrellenar el formulario.
     */
    public static String construirDescripcionClase(ClaseDeportiva clase) {
        if (clase == null) {
            throw new IllegalArgumentException("La clase deportiva es obligatoria.");
        }
        String actividad = clase.getActividad() != null ? clase.getActividad().trim() : "";
        return actividad + " - " + clase.getFechaFormateada() + " " + clase.getHoraFormateada();
    }

    /**
     * Genera el enlace público prerrellenado del Google Form para una clase concreta,
     * codificando primero cada parámetro en UTF-8 para preservar tildes, espacios y el carácter '&'.
     */
    public String construirUrlFormularioPrerrellenado(ClaseDeportiva clase) {
        validarParaQr();
        if (clase == null || clase.getId() == null) {
            throw new IllegalArgumentException("Seleccione una clase válida guardada en PostgreSQL.");
        }
        String idCodificado = codificarComponenteUrl(String.valueOf(clase.getId()));
        String detalleCodificado = codificarComponenteUrl(construirDescripcionClase(clase));
        return urlPlantilla
                .replace(MARCADOR_CLASE_ID, idCodificado)
                .replace(MARCADOR_CLASE_DETALLE, detalleCodificado);
    }

    /**
     * Codifica un valor de parámetro de consulta en UTF-8 usando %20 para espacios.
     */
    public static String codificarComponenteUrl(String valor) {
        if (valor == null) {
            return "";
        }
        return URLEncoder.encode(valor, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static boolean esValorFaltante(String valor) {
        return valor == null || valor.isBlank() || valor.contains("REEMPLAZAR_");
    }

    private static String limpiar(String valor) {
        return valor != null ? valor.trim() : null;
    }

    public Path getRutaArchivo() {
        return rutaArchivo;
    }

    public boolean isArchivoEncontrado() {
        return archivoEncontrado;
    }

    public String getFormId() {
        return formId;
    }

    public String getUrlPlantilla() {
        return urlPlantilla;
    }

    public String getQuestionIdClaseId() {
        return questionIdClaseId;
    }

    public String getQuestionIdClaseDetalle() {
        return questionIdClaseDetalle;
    }

    public Path getRutaCredencialesOAuth() {
        return rutaCredencialesOAuth;
    }

    public Path getRutaTokenOAuth() {
        return rutaTokenOAuth;
    }
}

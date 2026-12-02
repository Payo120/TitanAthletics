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
 * Carga la configuración de Google Forms (enlace prerrellenado, IDs de preguntas y rutas OAuth).
 * Parte de los valores públicos incluidos en el classpath ({@code /config/google-forms-publico.properties})
 * para que los códigos QR funcionen inmediatamente sin secretos, y superpone cualquier archivo local
 * en {@code config/google-forms.local.properties} (o la ruta indicada en {@code GOOGLE_FORMS_CONFIG}).
 */
public class ConfiguracionGoogleForms {

    public static final String RECURSO_PUBLICO_POR_DEFECTO = "/config/google-forms-publico.properties";
    public static final String RUTA_POR_DEFECTO = "config/google-forms.local.properties";
    public static final String MARCADOR_CLASE_ID = "{claseId}";
    public static final String MARCADOR_CLASE_DETALLE = "{claseDetalle}";
    public static final String MARCADOR_CLASE_OPCION = "{claseOpcion}";

    private final Path rutaArchivo;
    private final boolean archivoEncontrado;
    private final String formId;
    private final String urlPlantilla;
    private final String urlSheetsCsv;
    private final String questionIdClaseId;
    private final String questionIdClaseDetalle;
    private final String questionIdClaseOpcion;
    private final String questionIdNombreCompleto;
    private final String questionIdDocumento;
    private final String questionIdTelefono;
    private final String questionIdPlanMembresia;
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
        this(
                rutaArchivo,
                archivoEncontrado,
                formId,
                urlPlantilla,
                null,
                questionIdClaseId,
                questionIdClaseDetalle,
                null,
                null,
                null,
                null,
                null,
                rutaCredencialesOAuth,
                rutaTokenOAuth
        );
    }

    public ConfiguracionGoogleForms(
            Path rutaArchivo,
            boolean archivoEncontrado,
            String formId,
            String urlPlantilla,
            String questionIdClaseId,
            String questionIdClaseDetalle,
            String questionIdClaseOpcion,
            String questionIdNombreCompleto,
            String questionIdDocumento,
            String questionIdTelefono,
            String questionIdPlanMembresia,
            Path rutaCredencialesOAuth,
            Path rutaTokenOAuth
    ) {
        this(
                rutaArchivo,
                archivoEncontrado,
                formId,
                urlPlantilla,
                null,
                questionIdClaseId,
                questionIdClaseDetalle,
                questionIdClaseOpcion,
                questionIdNombreCompleto,
                questionIdDocumento,
                questionIdTelefono,
                questionIdPlanMembresia,
                rutaCredencialesOAuth,
                rutaTokenOAuth
        );
    }

    public ConfiguracionGoogleForms(
            Path rutaArchivo,
            boolean archivoEncontrado,
            String formId,
            String urlPlantilla,
            String urlSheetsCsv,
            String questionIdClaseId,
            String questionIdClaseDetalle,
            String questionIdClaseOpcion,
            String questionIdNombreCompleto,
            String questionIdDocumento,
            String questionIdTelefono,
            String questionIdPlanMembresia,
            Path rutaCredencialesOAuth,
            Path rutaTokenOAuth
    ) {
        this.rutaArchivo = rutaArchivo;
        this.archivoEncontrado = archivoEncontrado;
        this.formId = limpiar(formId);
        this.urlPlantilla = limpiar(urlPlantilla);
        this.urlSheetsCsv = limpiar(urlSheetsCsv);
        this.questionIdClaseId = limpiar(questionIdClaseId);
        this.questionIdClaseDetalle = limpiar(questionIdClaseDetalle);
        this.questionIdClaseOpcion = limpiar(questionIdClaseOpcion);
        this.questionIdNombreCompleto = limpiar(questionIdNombreCompleto);
        this.questionIdDocumento = limpiar(questionIdDocumento);
        this.questionIdTelefono = limpiar(questionIdTelefono);
        this.questionIdPlanMembresia = limpiar(questionIdPlanMembresia);
        this.rutaCredencialesOAuth = rutaCredencialesOAuth;
        this.rutaTokenOAuth = rutaTokenOAuth;
    }

    /**
     * Carga la configuración pública incluida en el classpath y superpone el archivo local
     * definido en {@code GOOGLE_FORMS_CONFIG} o {@code config/google-forms.local.properties} si existe.
     */
    public static ConfiguracionGoogleForms cargar() {
        return cargarDesde(resolverRutaConfig());
    }

    public static ConfiguracionGoogleForms cargarDesde(Path ruta) {
        Path rutaEfectiva = ruta != null ? ruta : Path.of(RUTA_POR_DEFECTO);
        Properties props = cargarDefaultsPublicos();
        boolean hayDefaultsPublicos = !props.isEmpty();
        boolean archivoLocalEncontrado = ruta != null && Files.exists(ruta);

        if (archivoLocalEncontrado) {
            Properties locales = new Properties();
            try (InputStream in = Files.newInputStream(ruta);
                 InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                locales.load(reader);
            } catch (IOException ex) {
                throw new IllegalStateException("No se pudo leer el archivo de configuración " + ruta + ": " + ex.getMessage(), ex);
            }
            for (String clave : locales.stringPropertyNames()) {
                String valorLocal = locales.getProperty(clave);
                if (valorLocal == null || valorLocal.isBlank()) {
                    continue;
                }
                String valorBase = props.getProperty(clave);
                // Evita que un marcador REEMPLAZAR_... local oculte un valor público ya válido.
                if (!esValorFaltante(valorBase) && esValorFaltante(valorLocal)) {
                    continue;
                }
                props.setProperty(clave, valorLocal.trim());
            }
        }

        if (!archivoLocalEncontrado && !hayDefaultsPublicos) {
            return new ConfiguracionGoogleForms(
                    rutaEfectiva,
                    false,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    Path.of("config/google-oauth-credentials.local.json"),
                    Path.of("config/google-oauth-token.local.json")
            );
        }

        String credPath = props.getProperty("google.oauth.credentials.path", "config/google-oauth-credentials.local.json").trim();
        String tokenPath = props.getProperty("google.oauth.token.path", "config/google-oauth-token.local.json").trim();

        return new ConfiguracionGoogleForms(
                rutaEfectiva,
                true,
                props.getProperty("google.form.id"),
                props.getProperty("google.form.url.plantilla"),
                props.getProperty("google.sheets.csv.url"),
                props.getProperty("google.form.question.claseId"),
                props.getProperty("google.form.question.claseDetalle"),
                props.getProperty("google.form.question.claseOpcion"),
                props.getProperty("google.form.question.nombreCompleto"),
                props.getProperty("google.form.question.documento"),
                props.getProperty("google.form.question.telefono"),
                props.getProperty("google.form.question.planMembresia"),
                Path.of(credPath),
                Path.of(tokenPath)
        );
    }

    private static Properties cargarDefaultsPublicos() {
        Properties props = new Properties();
        try (InputStream in = ConfiguracionGoogleForms.class.getResourceAsStream(RECURSO_PUBLICO_POR_DEFECTO)) {
            if (in != null) {
                try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                    props.load(reader);
                }
            }
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo leer la configuración pública por defecto de Google Forms: " + ex.getMessage(), ex);
        }
        return props;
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

    public boolean estaListaParaSincronizarPorApi() {
        return archivoEncontrado
                && !esValorFaltante(formId)
                && !esValorFaltante(questionIdClaseId)
                && rutaCredencialesOAuth != null
                && Files.exists(rutaCredencialesOAuth);
    }

    public boolean estaListaParaSincronizarPorSheets() {
        return archivoEncontrado
                && !esValorFaltante(formId)
                && !esValorFaltante(urlSheetsCsv)
                && urlSheetsCsv.startsWith("https://");
    }

    public boolean estaListaParaSincronizar() {
        return estaListaParaSincronizarPorApi() || estaListaParaSincronizarPorSheets();
    }

    /**
     * Construye el cliente de lectura de respuestas activo:
     * usa Google Forms API (OAuth) si el equipo configuró credenciales locales completas,
     * o el lector público CSV de Google Sheets vinculado al formulario por defecto.
     */
    public FuenteRespuestasFormulario crearFuenteRespuestas() {
        if (estaListaParaSincronizarPorApi()) {
            return new GoogleFormsApiClient(this);
        }
        if (estaListaParaSincronizarPorSheets()) {
            return new GoogleSheetsPublicoClient(urlSheetsCsv);
        }
        validarParaSincronizar();
        return new GoogleFormsApiClient(this);
    }

    /**
     * Construye la descripción completa de la clase (actividad, instructor, fecha, hora y cupos)
     * para mostrarla en el formulario prerrellenado y en la vista previa JavaFX.
     */
    public static String construirDescripcionClase(ClaseDeportiva clase) {
        if (clase == null) {
            throw new IllegalArgumentException("La clase deportiva es obligatoria.");
        }
        String actividad = clase.getActividad() != null ? clase.getActividad().trim() : "";
        String instructor = clase.getInstructor() != null ? clase.getInstructor().trim() : "";
        int disponibles = clase.getCupoDisponible();
        String textoCupos = disponibles == 1 ? "1 cupo disp." : disponibles + " cupos disp.";
        if (instructor.isBlank()) {
            return actividad + " - " + clase.getFechaFormateada() + " " + clase.getHoraFormateada()
                    + " (" + textoCupos + ")";
        }
        return actividad + " — " + instructor + " · "
                + clase.getFechaFormateada() + " " + clase.getHoraFormateada()
                + " (" + textoCupos + ")";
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
        String opcionCodificada = codificarComponenteUrl(
                clase.getId() + " | " + construirDescripcionClase(clase)
        );
        return urlPlantilla
                .replace(MARCADOR_CLASE_ID, idCodificado)
                .replace(MARCADOR_CLASE_DETALLE, detalleCodificado)
                .replace(MARCADOR_CLASE_OPCION, opcionCodificada);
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
        if (valor == null) {
            return null;
        }
        String t = valor.trim();
        return t.isEmpty() || t.contains("REEMPLAZAR_") ? t : t;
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

    public String getUrlSheetsCsv() {
        return urlSheetsCsv;
    }

    public String getQuestionIdClaseId() {
        return questionIdClaseId;
    }

    public String getQuestionIdClaseDetalle() {
        return questionIdClaseDetalle;
    }

    public String getQuestionIdClaseOpcion() {
        return questionIdClaseOpcion;
    }

    public String getQuestionIdNombreCompleto() {
        return questionIdNombreCompleto;
    }

    public String getQuestionIdDocumento() {
        return questionIdDocumento;
    }

    public String getQuestionIdTelefono() {
        return questionIdTelefono;
    }

    public String getQuestionIdPlanMembresia() {
        return questionIdPlanMembresia;
    }

    public Path getRutaCredencialesOAuth() {
        return rutaCredencialesOAuth;
    }

    public Path getRutaTokenOAuth() {
        return rutaTokenOAuth;
    }
}

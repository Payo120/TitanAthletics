package org.example.titanathletics.integracion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Cliente REST (Java 21 {@link HttpClient}) para {@code forms.responses.list} de Google Forms API v1.
 * Recorre todas las páginas mediante {@code nextPageToken}, lee {@code responseId},
 * {@code respondentEmail}, marcas de tiempo y los valores de las preguntas configuradas por {@code questionId}.
 */
public class GoogleFormsApiClient implements FuenteRespuestasFormulario {

    public static final String BASE_URL_POR_DEFECTO = "https://forms.googleapis.com";
    private static final int TAMANO_PAGINA = 100;

    private final String baseUrl;
    private final String questionIdClaseId;
    private final String questionIdClaseDetalle;
    private final ProveedorToken proveedorToken;
    private final HttpClient httpClient;
    private final Duration timeoutSolicitud;
    private final ObjectMapper mapper;

    public interface ProveedorToken {
        String obtenerToken();

        String refrescarToken();
    }

    public GoogleFormsApiClient(ConfiguracionGoogleForms configuracion) {
        this(
                BASE_URL_POR_DEFECTO,
                configuracion.getQuestionIdClaseId(),
                configuracion.getQuestionIdClaseDetalle(),
                crearProveedorOAuth(configuracion),
                Duration.ofSeconds(10),
                Duration.ofSeconds(20)
        );
    }

    public GoogleFormsApiClient(
            String baseUrl,
            String questionIdClaseId,
            String questionIdClaseDetalle,
            ProveedorToken proveedorToken,
            Duration timeoutConexion,
            Duration timeoutSolicitud
    ) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.questionIdClaseId = questionIdClaseId != null ? questionIdClaseId.trim() : "";
        this.questionIdClaseDetalle = questionIdClaseDetalle != null ? questionIdClaseDetalle.trim() : "";
        this.proveedorToken = proveedorToken;
        this.timeoutSolicitud = timeoutSolicitud;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(timeoutConexion)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        this.mapper = new ObjectMapper();
    }

    private static ProveedorToken crearProveedorOAuth(ConfiguracionGoogleForms config) {
        GoogleOAuthDesktopClient oauth = new GoogleOAuthDesktopClient(
                config.getRutaCredencialesOAuth(),
                config.getRutaTokenOAuth()
        );
        return new ProveedorToken() {
            @Override
            public String obtenerToken() {
                return oauth.obtenerAccessToken();
            }

            @Override
            public String refrescarToken() {
                return oauth.forzarRefrescoAccessToken();
            }
        };
    }

    @Override
    public List<RespuestaFormularioQr> listarRespuestas(String formId) {
        if (formId == null || formId.isBlank()) {
            throw new ErrorConexionGoogleFormsException("El identificador del Google Form (google.form.id) está vacío.");
        }

        List<RespuestaFormularioQr> acumuladas = new ArrayList<>();
        Set<String> tokensVistos = new HashSet<>();
        String tokenAcceso = proveedorToken.obtenerToken();
        String pageToken = null;
        boolean reintento401Usado = false;

        do {
            String url = construirUrlListado(formId, pageToken);
            HttpResponse<String> resp = ejecutarGet(url, tokenAcceso);

            if (resp.statusCode() == 401 && !reintento401Usado) {
                reintento401Usado = true;
                tokenAcceso = proveedorToken.refrescarToken();
                resp = ejecutarGet(url, tokenAcceso);
            }

            validarCodigoHttp(resp.statusCode());

            JsonNode raiz = parsearJson(resp.body());
            JsonNode lista = raiz.path("responses");
            if (lista.isArray()) {
                for (JsonNode item : lista) {
                    RespuestaFormularioQr parsed = convertirRespuesta(item);
                    if (parsed != null) {
                        acumuladas.add(parsed);
                    }
                }
            }

            String siguiente = raiz.path("nextPageToken").asText(null);
            if (siguiente != null && !siguiente.isBlank()) {
                if (!tokensVistos.add(siguiente)) {
                    throw new ErrorConexionGoogleFormsException(
                            "Google Forms API devolvió un nextPageToken repetido durante la paginación."
                    );
                }
                pageToken = siguiente;
            } else {
                pageToken = null;
            }
        } while (pageToken != null);

        return acumuladas;
    }

    private String construirUrlListado(String formId, String pageToken) {
        StringBuilder sb = new StringBuilder();
        sb.append(baseUrl)
                .append("/v1/forms/")
                .append(ConfiguracionGoogleForms.codificarComponenteUrl(formId.trim()))
                .append("/responses?pageSize=")
                .append(TAMANO_PAGINA);
        if (pageToken != null && !pageToken.isBlank()) {
            sb.append("&pageToken=").append(ConfiguracionGoogleForms.codificarComponenteUrl(pageToken));
        }
        return sb.toString();
    }

    private HttpResponse<String> ejecutarGet(String url, String tokenAcceso) {
        HttpRequest solicitud = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeoutSolicitud)
                .header("Authorization", "Bearer " + tokenAcceso)
                .header("Accept", "application/json")
                .GET()
                .build();
        try {
            return httpClient.send(solicitud, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ErrorConexionGoogleFormsException("La consulta a Google Forms fue interrumpida.", ex);
        } catch (IOException ex) {
            throw new ErrorConexionGoogleFormsException(
                    "No se pudo conectar con Google Forms API. Verifique la conexión a Internet e intente de nuevo.", ex
            );
        }
    }

    private void validarCodigoHttp(int status) {
        if (status == 200) {
            return;
        }
        if (status == 401) {
            throw new ErrorConexionGoogleFormsException(
                    "La autorización con Google expiró o fue rechazada (HTTP 401). Vuelva a autorizar la cuenta."
            );
        }
        if (status == 403) {
            throw new ErrorConexionGoogleFormsException(
                    "La cuenta de Google autorizada no tiene permisos para leer respuestas de este formulario (HTTP 403)."
            );
        }
        if (status == 404) {
            throw new ErrorConexionGoogleFormsException(
                    "No se encontró el Google Form configurado (HTTP 404). Verifique 'google.form.id' (debe ser el ID editable)."
            );
        }
        if (status == 429 || status >= 500) {
            throw new ErrorConexionGoogleFormsException(
                    "Google Forms API no está disponible temporalmente (HTTP " + status + "). Puede reintentar en unos segundos."
            );
        }
        throw new ErrorConexionGoogleFormsException(
                "Error inesperado al consultar Google Forms API (HTTP " + status + ")."
        );
    }

    private JsonNode parsearJson(String cuerpo) {
        try {
            return mapper.readTree(cuerpo != null && !cuerpo.isBlank() ? cuerpo : "{}");
        } catch (IOException ex) {
            throw new ErrorConexionGoogleFormsException(
                    "Google Forms API devolvió una respuesta JSON inválida.", ex
            );
        }
    }

    private RespuestaFormularioQr convertirRespuesta(JsonNode item) {
        String responseId = textoONull(item.path("responseId"));
        if (responseId == null) {
            return null;
        }
        String correo = textoONull(item.path("respondentEmail"));
        Instant instante = parsearInstante(textoONull(item.path("createTime")));
        if (instante == null) {
            instante = parsearInstante(textoONull(item.path("lastSubmittedTime")));
        }

        JsonNode answers = item.path("answers");
        String claseIdTexto = extraerValorPreguntaTexto(answers, questionIdClaseId);
        String claseDetalleTexto = extraerValorPreguntaTexto(answers, questionIdClaseDetalle);

        return new RespuestaFormularioQr(responseId, correo, claseIdTexto, claseDetalleTexto, instante);
    }

    private static String extraerValorPreguntaTexto(JsonNode answersNode, String questionId) {
        if (answersNode == null || answersNode.isMissingNode() || questionId == null || questionId.isBlank()) {
            return null;
        }
        JsonNode pregunta = answersNode.path(questionId);
        JsonNode arreglo = pregunta.path("textAnswers").path("answers");
        if (arreglo.isArray() && !arreglo.isEmpty()) {
            return textoONull(arreglo.get(0).path("value"));
        }
        return null;
    }

    private static String textoONull(JsonNode nodo) {
        if (nodo == null || nodo.isMissingNode() || nodo.isNull()) {
            return null;
        }
        String valor = nodo.asText("").trim();
        return valor.isEmpty() ? null : valor;
    }

    private static Instant parsearInstante(String iso) {
        if (iso == null || iso.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(iso);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }
}

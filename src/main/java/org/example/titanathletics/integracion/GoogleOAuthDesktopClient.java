package org.example.titanathletics.integracion;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Cliente OAuth 2.0 para aplicación de escritorio (Installed App con loopback + PKCE)
 * utilizando únicamente el permiso de solo lectura {@code forms.responses.readonly}.
 * Lee las credenciales descargadas de Google Cloud Console y guarda el token local para
 * reutilizarlo y refrescarlo automáticamente entre reinicios.
 */
public class GoogleOAuthDesktopClient {

    public static final String SCOPE_FORMS_RESPONSES_READONLY =
            "https://www.googleapis.com/auth/forms.responses.readonly";

    private static final String AUTH_URI_DEFECTO = "https://accounts.google.com/o/oauth2/auth";
    private static final String TOKEN_URI_DEFECTO = "https://oauth2.googleapis.com/token";
    private static final long MARGEN_EXPIRACION_SEG = 60L;

    private final Path rutaCredenciales;
    private final Path rutaToken;
    private final HttpClient httpClient;
    private final ObjectMapper mapper;
    private final Consumer<URI> lanzadorNavegador;
    private final Duration timeoutAutorizacion;

    public GoogleOAuthDesktopClient(Path rutaCredenciales, Path rutaToken) {
        this(
                rutaCredenciales,
                rutaToken,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                GoogleOAuthDesktopClient::abrirNavegadorSistema,
                Duration.ofMinutes(3)
        );
    }

    public GoogleOAuthDesktopClient(
            Path rutaCredenciales,
            Path rutaToken,
            HttpClient httpClient,
            Consumer<URI> lanzadorNavegador,
            Duration timeoutAutorizacion
    ) {
        this.rutaCredenciales = rutaCredenciales;
        this.rutaToken = rutaToken;
        this.httpClient = httpClient;
        this.mapper = new ObjectMapper();
        this.lanzadorNavegador = lanzadorNavegador;
        this.timeoutAutorizacion = timeoutAutorizacion;
    }

    /**
     * Devuelve un access_token válido: reutiliza el guardado en disco si sigue vigente,
     * lo refresca con refresh_token si expiró, o inicia la autorización en el navegador si aún no existe.
     */
    public synchronized String obtenerAccessToken() {
        CredencialesCliente creds = leerCredencialesCliente();
        TokenGuardado token = leerTokenGuardado();
        long ahora = Instant.now().getEpochSecond();

        if (token != null && token.accessToken() != null && !token.accessToken().isBlank()
                && token.expiresAtEpochSec() > ahora + MARGEN_EXPIRACION_SEG) {
            return token.accessToken();
        }

        if (token != null && token.refreshToken() != null && !token.refreshToken().isBlank()) {
            TokenGuardado refrescado = intentarRefrescar(creds, token.refreshToken());
            if (refrescado != null) {
                guardarToken(refrescado);
                return refrescado.accessToken();
            }
        }

        TokenGuardado nuevo = autorizarEnNavegador(creds);
        guardarToken(nuevo);
        return nuevo.accessToken();
    }

    /**
     * Fuerza la renovación del access_token (por ejemplo, si Google Forms API respondió HTTP 401).
     */
    public synchronized String forzarRefrescoAccessToken() {
        CredencialesCliente creds = leerCredencialesCliente();
        TokenGuardado token = leerTokenGuardado();
        if (token != null && token.refreshToken() != null && !token.refreshToken().isBlank()) {
            TokenGuardado refrescado = intentarRefrescar(creds, token.refreshToken());
            if (refrescado != null) {
                guardarToken(refrescado);
                return refrescado.accessToken();
            }
        }
        TokenGuardado nuevo = autorizarEnNavegador(creds);
        guardarToken(nuevo);
        return nuevo.accessToken();
    }

    private CredencialesCliente leerCredencialesCliente() {
        if (rutaCredenciales == null || !Files.exists(rutaCredenciales)) {
            throw new ErrorConexionGoogleFormsException(
                    "No se encontró el archivo de credenciales OAuth de Google en '" + rutaCredenciales + "'."
            );
        }
        try {
            JsonNode raiz = mapper.readTree(Files.readString(rutaCredenciales, StandardCharsets.UTF_8));
            JsonNode nodo = raiz.has("installed") ? raiz.get("installed") : raiz;
            String clientId = nodo.path("client_id").asText("").trim();
            String clientSecret = nodo.path("client_secret").asText("").trim();
            String authUri = nodo.path("auth_uri").asText(AUTH_URI_DEFECTO).trim();
            String tokenUri = nodo.path("token_uri").asText(TOKEN_URI_DEFECTO).trim();

            if (clientId.isBlank()) {
                throw new ErrorConexionGoogleFormsException(
                        "El archivo de credenciales OAuth no contiene 'installed.client_id'."
                );
            }
            return new CredencialesCliente(clientId, clientSecret, authUri, tokenUri);
        } catch (ErrorConexionGoogleFormsException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ErrorConexionGoogleFormsException(
                    "No se pudo leer el archivo de credenciales OAuth de Google.", ex
            );
        }
    }

    private TokenGuardado leerTokenGuardado() {
        if (rutaToken == null || !Files.exists(rutaToken)) {
            return null;
        }
        try {
            JsonNode nodo = mapper.readTree(Files.readString(rutaToken, StandardCharsets.UTF_8));
            String accessToken = nodo.path("access_token").asText(null);
            String refreshToken = nodo.path("refresh_token").asText(null);
            long expiresAt = nodo.path("expires_at_epoch_sec").asLong(0L);
            return new TokenGuardado(accessToken, refreshToken, expiresAt);
        } catch (IOException ex) {
            return null;
        }
    }

    private void guardarToken(TokenGuardado token) {
        if (rutaToken == null) {
            return;
        }
        try {
            Path padre = rutaToken.toAbsolutePath().getParent();
            if (padre != null) {
                Files.createDirectories(padre);
            }
            ObjectNode json = mapper.createObjectNode();
            json.put("access_token", token.accessToken());
            if (token.refreshToken() != null) {
                json.put("refresh_token", token.refreshToken());
            }
            json.put("expires_at_epoch_sec", token.expiresAtEpochSec());
            json.put("scope", SCOPE_FORMS_RESPONSES_READONLY);
            Files.writeString(rutaToken, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(json), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new ErrorConexionGoogleFormsException(
                    "Se autorizó el acceso con Google, pero no se pudo guardar el token local en '" + rutaToken + "'.", ex
            );
        }
    }

    private TokenGuardado intentarRefrescar(CredencialesCliente creds, String refreshToken) {
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append("grant_type=refresh_token");
        cuerpo.append("&client_id=").append(ConfiguracionGoogleForms.codificarComponenteUrl(creds.clientId()));
        if (!creds.clientSecret().isBlank()) {
            cuerpo.append("&client_secret=").append(ConfiguracionGoogleForms.codificarComponenteUrl(creds.clientSecret()));
        }
        cuerpo.append("&refresh_token=").append(ConfiguracionGoogleForms.codificarComponenteUrl(refreshToken));

        HttpRequest solicitud = HttpRequest.newBuilder(URI.create(creds.tokenUri()))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(cuerpo.toString(), StandardCharsets.UTF_8))
                .build();

        try {
            HttpResponse<String> resp = httpClient.send(solicitud, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 200) {
                return parsearRespuestaToken(resp.body(), refreshToken);
            }
            // Si el token fue revocado (invalid_grant), devolvemos null para volver a autorizar.
            if (resp.statusCode() == 400 && resp.body() != null && resp.body().contains("invalid_grant")) {
                return null;
            }
            throw new ErrorConexionGoogleFormsException(
                    "Google OAuth respondió HTTP " + resp.statusCode() + " al renovar el token de acceso."
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ErrorConexionGoogleFormsException("Se interrumpió la renovación del token de Google.", ex);
        } catch (IOException ex) {
            throw new ErrorConexionGoogleFormsException(
                    "No se pudo conectar con Google OAuth para renovar la sesión. Verifique la conexión a Internet.", ex
            );
        }
    }

    private TokenGuardado autorizarEnNavegador(CredencialesCliente creds) {
        String state = generarAleatorioUrlSeguro(24);
        String codeVerifier = generarAleatorioUrlSeguro(48);
        String codeChallenge = calcularPkceS256(codeVerifier);

        CompletableFuture<String> codigoFuturo = new CompletableFuture<>();
        HttpServer servidorLocal = null;
        try {
            servidorLocal = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            int puerto = servidorLocal.getAddress().getPort();
            String redirectUri = "http://127.0.0.1:" + puerto + "/callback";

            servidorLocal.createContext("/callback", exchange -> manejarCallbackOAuth(exchange, state, codigoFuturo));
            servidorLocal.start();

            String authUrl = creds.authUri()
                    + "?client_id=" + ConfiguracionGoogleForms.codificarComponenteUrl(creds.clientId())
                    + "&redirect_uri=" + ConfiguracionGoogleForms.codificarComponenteUrl(redirectUri)
                    + "&response_type=code"
                    + "&scope=" + ConfiguracionGoogleForms.codificarComponenteUrl(SCOPE_FORMS_RESPONSES_READONLY)
                    + "&access_type=offline"
                    + "&prompt=consent"
                    + "&state=" + ConfiguracionGoogleForms.codificarComponenteUrl(state)
                    + "&code_challenge=" + ConfiguracionGoogleForms.codificarComponenteUrl(codeChallenge)
                    + "&code_challenge_method=S256";

            lanzadorNavegador.accept(URI.create(authUrl));

            String codigoAutorizacion = codigoFuturo.get(timeoutAutorizacion.toSeconds(), TimeUnit.SECONDS);
            return intercambiarCodigoPorToken(creds, codigoAutorizacion, redirectUri, codeVerifier);
        } catch (TimeoutException ex) {
            throw new ErrorConexionGoogleFormsException(
                    "Tiempo de espera agotado al autorizar la cuenta de Google en el navegador. Vuelva a intentar.", ex
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ErrorConexionGoogleFormsException("La autorización con Google fue interrumpida.", ex);
        } catch (ErrorConexionGoogleFormsException ex) {
            throw ex;
        } catch (Exception ex) {
            String msg = ex.getCause() != null && ex.getCause().getMessage() != null
                    ? ex.getCause().getMessage()
                    : ex.getMessage();
            throw new ErrorConexionGoogleFormsException(
                    "No se pudo completar la autorización OAuth con Google: " + msg, ex
            );
        } finally {
            if (servidorLocal != null) {
                servidorLocal.stop(1);
            }
        }
    }

    private void manejarCallbackOAuth(HttpExchange exchange, String stateEsperado, CompletableFuture<String> codigoFuturo)
            throws IOException {
        Map<String, String> params = parsearQuery(exchange.getRequestURI().getRawQuery());
        String error = params.get("error");
        String stateRecibido = params.get("state");
        String code = params.get("code");

        if (error != null && !error.isBlank()) {
            responderHtml(exchange, 400, "Autorización cancelada",
                    "No se completó el permiso en Google (" + error + "). Puedes cerrar esta pestaña y reintentar en Titan Athletics.");
            codigoFuturo.completeExceptionally(
                    new ErrorConexionGoogleFormsException("La autorización en Google fue cancelada (" + error + ").")
            );
            return;
        }

        if (!stateEsperado.equals(stateRecibido) || code == null || code.isBlank()) {
            responderHtml(exchange, 400, "Respuesta inválida",
                    "La respuesta de autorización no es válida. Cierra esta pestaña y vuelve a intentar desde Titan Athletics.");
            codigoFuturo.completeExceptionally(
                    new ErrorConexionGoogleFormsException("Respuesta OAuth inválida: parámetro state o code incorrecto.")
            );
            return;
        }

        responderHtml(exchange, 200, "Titan Athletics autorizado",
                "Autorización completada correctamente. Ya puedes cerrar esta pestaña y volver a Titan Athletics.");
        codigoFuturo.complete(code);
    }

    private TokenGuardado intercambiarCodigoPorToken(
            CredencialesCliente creds,
            String code,
            String redirectUri,
            String codeVerifier
    ) {
        StringBuilder cuerpo = new StringBuilder();
        cuerpo.append("grant_type=authorization_code");
        cuerpo.append("&code=").append(ConfiguracionGoogleForms.codificarComponenteUrl(code));
        cuerpo.append("&client_id=").append(ConfiguracionGoogleForms.codificarComponenteUrl(creds.clientId()));
        if (!creds.clientSecret().isBlank()) {
            cuerpo.append("&client_secret=").append(ConfiguracionGoogleForms.codificarComponenteUrl(creds.clientSecret()));
        }
        cuerpo.append("&redirect_uri=").append(ConfiguracionGoogleForms.codificarComponenteUrl(redirectUri));
        cuerpo.append("&code_verifier=").append(ConfiguracionGoogleForms.codificarComponenteUrl(codeVerifier));

        HttpRequest solicitud = HttpRequest.newBuilder(URI.create(creds.tokenUri()))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(cuerpo.toString(), StandardCharsets.UTF_8))
                .build();

        try {
            HttpResponse<String> resp = httpClient.send(solicitud, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                throw new ErrorConexionGoogleFormsException(
                        "Google OAuth rechazó el intercambio del código de autorización (HTTP " + resp.statusCode() + ")."
                );
            }
            return parsearRespuestaToken(resp.body(), null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ErrorConexionGoogleFormsException("Se interrumpió el intercambio del token OAuth.", ex);
        } catch (IOException ex) {
            throw new ErrorConexionGoogleFormsException(
                    "Error de red al obtener el token de acceso desde Google OAuth.", ex
            );
        }
    }

    private TokenGuardado parsearRespuestaToken(String json, String refreshTokenAnterior) throws IOException {
        JsonNode nodo = mapper.readTree(json);
        String accessToken = nodo.path("access_token").asText("");
        if (accessToken.isBlank()) {
            throw new ErrorConexionGoogleFormsException("Google OAuth no devolvió un access_token válido.");
        }
        String refreshToken = nodo.path("refresh_token").asText("");
        if (refreshToken.isBlank()) {
            refreshToken = refreshTokenAnterior;
        }
        long expiresIn = nodo.path("expires_in").asLong(3600L);
        long expiresAt = Instant.now().getEpochSecond() + Math.max(60L, expiresIn);
        return new TokenGuardado(accessToken, refreshToken, expiresAt);
    }

    private static void abrirNavegadorSistema(URI uri) {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            try {
                Desktop.getDesktop().browse(uri);
                return;
            } catch (IOException ex) {
                throw new ErrorConexionGoogleFormsException(
                        "No se pudo abrir el navegador para iniciar sesión en Google: " + ex.getMessage(), ex
                );
            }
        }
        throw new ErrorConexionGoogleFormsException(
                "El entorno actual no permite abrir un navegador del sistema para autorizar Google OAuth."
        );
    }

    private static void responderHtml(HttpExchange exchange, int status, String titulo, String mensaje) throws IOException {
        String html = "<!DOCTYPE html><html lang='es'><head><meta charset='UTF-8'><title>" + titulo + "</title>"
                + "<style>body{font-family:'Segoe UI',Arial,sans-serif;background:#F4F7FA;color:#0F2942;display:flex;"
                + "align-items:center;justify-content:center;min-height:100vh;margin:0;}"
                + ".card{background:#fff;border:1px solid #DCE5EF;border-radius:12px;padding:28px 32px;max-width:440px;"
                + "box-shadow:0 4px 16px rgba(15,41,66,.08);text-align:center;}"
                + "h1{margin:0 0 12px;font-size:20px;color:#0F2942;}p{margin:0;color:#475569;line-height:1.5;}</style>"
                + "</head><body><div class='card'><h1>" + titulo + "</h1><p>" + mensaje + "</p></div></body></html>";
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static Map<String, String> parsearQuery(String rawQuery) {
        Map<String, String> params = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return params;
        }
        for (String par : rawQuery.split("&")) {
            int idx = par.indexOf('=');
            if (idx > 0) {
                String clave = URLDecoder.decode(par.substring(0, idx), StandardCharsets.UTF_8);
                String valor = URLDecoder.decode(par.substring(idx + 1), StandardCharsets.UTF_8);
                params.put(clave, valor);
            }
        }
        return params;
    }

    private static String generarAleatorioUrlSeguro(int bytes) {
        byte[] buffer = new byte[bytes];
        new SecureRandom().nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    private static String calcularPkceS256(String codeVerifier) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Algoritmo SHA-256 no disponible en la JVM.", ex);
        }
    }

    private record CredencialesCliente(String clientId, String clientSecret, String authUri, String tokenUri) {
    }

    private record TokenGuardado(String accessToken, String refreshToken, long expiresAtEpochSec) {
    }
}

package org.example.titanathletics.integracion;

import com.sun.net.httpserver.HttpServer;
import org.example.titanathletics.model.ClaseDeportiva;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas independientes de cuenta Google o Internet para:
 * - Doble codificación URL hacia QuickChart QR Code API (preservando tildes, espacios y '&').
 * - Descarga asíncrona y validación PNG de QuickChartQrClient.
 * - Paginación, refresco ante 401 y manejo de errores temporales en GoogleFormsApiClient.
 * - Renovación y caché local de tokens en GoogleOAuthDesktopClient.
 */
class IntegracionQrYGoogleFormsTest {

    // Cabecera PNG mínima válida para pruebas con servidor HTTP local
    private static final byte[] PNG_MINIMO = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
    };

    @Test
    void configuracionPublicaPorDefectoPermiteGenerarQrYSincronizarSinArchivoLocal(@TempDir Path tempDir) {
        Path archivoInexistente = tempDir.resolve("no-existe.local.properties");
        ConfiguracionGoogleForms config = ConfiguracionGoogleForms.cargarDesde(archivoInexistente);

        assertTrue(config.isArchivoEncontrado(), "Debe cargar la configuración pública embebida en el classpath");
        config.validarParaQr();
        assertTrue(config.estaListaParaSincronizarPorSheets(), "Debe tener el feed público CSV de Google Sheets listo");
        assertTrue(config.estaListaParaSincronizar(), "Debe poder sincronizar automáticamente sin archivo local ni OAuth");
        assertTrue(config.crearFuenteRespuestas() instanceof GoogleSheetsPublicoClient);

        ClaseDeportiva clase = new ClaseDeportiva();
        clase.setId(5L);
        clase.setActividad("Boxeo Recreativo");
        clase.setInstructor("Roberto Chávez");
        clase.setFecha(LocalDate.of(2026, 12, 5));
        clase.setHora(LocalTime.of(19, 0));
        clase.setCupoMaximo(12);

        String urlFormulario = config.construirUrlFormularioPrerrellenado(clase);
        assertTrue(urlFormulario.startsWith("https://docs.google.com/forms/d/e/"));
        assertTrue(urlFormulario.contains("entry.202772248=5"));
        assertTrue(urlFormulario.contains("entry.1799551584="));
        assertTrue(urlFormulario.contains("Boxeo%20Recreativo"));
    }

    @Test
    void googleSheetsPublicoClientParseaCsvRealYEsDeterminista() throws Exception {
        String csv = """
                "Marca temporal","Dirección de correo electrónico","ID de clase","Clase seleccionada","Clases disponibles en horario","Nombre completo","Documento de identificación","Teléfono","Plan de membresía"
                "1/12/2026 20:23:49","atorresparodi@gmail.com","5","Boxeo Recreativo — Roberto Chávez · 05/12/2026 19:00 (12 cupos disp.)","8 | Boxeo Recreativo Vivo","Alessandro Torres Parodi ","1610310051002J","84449802","Plan Mensual"
                "1/12/2026 20:27:09","rzahidbenjamin1@gmail.com","5","Boxeo Recreativo","8 | Boxeo Recreativo Vivo","Zahid Benjamin Reyes Lopez","001-030507-1049J","83867200","Plan Mensual"
                """;

        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/csv", exchange -> {
            byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/csv; charset=utf-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        servidor.start();

        try {
            String url = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/csv";
            GoogleSheetsPublicoClient client = new GoogleSheetsPublicoClient(url, Duration.ofSeconds(5), Duration.ofSeconds(5));

            List<RespuestaFormularioQr> primera = client.listarRespuestas("FORM-1");
            List<RespuestaFormularioQr> segunda = client.listarRespuestas("FORM-1");

            assertEquals(2, primera.size());
            assertEquals("atorresparodi@gmail.com", primera.get(0).correoVerificado());
            assertEquals("5", primera.get(0).claseIdTexto());
            assertEquals("Alessandro Torres Parodi", primera.get(0).nombreCompleto());
            assertEquals("1610310051002J", primera.get(0).documento());
            assertEquals("84449802", primera.get(0).telefono());
            assertEquals("Plan Mensual", primera.get(0).planMembresia());
            assertNotNull(primera.get(0).instanteEnvio());
            assertTrue(primera.get(0).responseId().startsWith("SHEET-"));
            assertEquals(primera.get(0).responseId(), segunda.get(0).responseId(), "El responseId debe ser idéntico en consultas sucesivas");
            assertFalse(primera.get(0).responseId().equals(primera.get(1).responseId()));
        } finally {
            servidor.stop(0);
        }
    }

    @Test
    void codificarUrlFormularioYQuickChartConservaIdTildesEspaciosYAmperand() throws Exception {
        ConfiguracionGoogleForms config = new ConfiguracionGoogleForms(
                Path.of("config/google-forms.local.properties"),
                true,
                "FORM-EDIT-123",
                "https://docs.google.com/forms/d/e/1FAIpQLDemo/viewform?usp=pp_url&entry.1001={claseId}&entry.2002={claseDetalle}",
                "qClaseId",
                "qClaseDetalle",
                Path.of("config/google-oauth-credentials.local.json"),
                Path.of("config/google-oauth-token.local.json")
        );

        ClaseDeportiva clase = new ClaseDeportiva();
        clase.setId(42L);
        clase.setActividad("Fuerza & Movilidad Física (Ñ)");
        clase.setInstructor("Laura Espinoza");
        clase.setFecha(LocalDate.of(2026, 12, 10));
        clase.setHora(LocalTime.of(18, 30));
        clase.setCupoMaximo(10);

        String urlFormulario = config.construirUrlFormularioPrerrellenado(clase);
        // El '&' dentro de la actividad debe ir codificado como %26 para no romper los parámetros del formulario
        assertTrue(urlFormulario.contains("entry.1001=42"));
        assertTrue(urlFormulario.contains("%26"));
        assertFalse(urlFormulario.contains("Fuerza & Movilidad"));

        AtomicReference<String> queryRecibidaPorQuickChart = new AtomicReference<>();
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/qr", exchange -> {
            queryRecibidaPorQuickChart.set(exchange.getRequestURI().getRawQuery());
            exchange.getResponseHeaders().set("Content-Type", "image/png");
            exchange.sendResponseHeaders(200, PNG_MINIMO.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(PNG_MINIMO);
            }
        });
        servidor.start();

        try {
            String baseUrl = "http://127.0.0.1:" + servidor.getAddress().getPort();
            QuickChartQrClient client = new QuickChartQrClient(baseUrl, Duration.ofSeconds(5), Duration.ofSeconds(5));
            byte[] png = client.generarQrPngAsync(urlFormulario).get(5, TimeUnit.SECONDS);

            assertTrue(QuickChartQrClient.esPngValido(png));

            // Simulamos lo que hace QuickChart al decodificar los parámetros GET de /qr
            Map<String, String> paramsQuickChart = parsearQuery(queryRecibidaPorQuickChart.get());
            assertEquals("300", paramsQuickChart.get("size"));
            assertEquals("png", paramsQuickChart.get("format"));

            // El valor decodificado de 'text' es exactamente lo que queda codificado dentro del QR
            String contenidoDelQr = paramsQuickChart.get("text");
            assertEquals(urlFormulario, contenidoDelQr);

            // Simulamos lo que abre el navegador del celular al escanear el QR
            URI uriEscaneada = URI.create(contenidoDelQr);
            Map<String, String> paramsFormulario = parsearQuery(uriEscaneada.getRawQuery());
            assertEquals("pp_url", paramsFormulario.get("usp"));
            assertEquals("42", paramsFormulario.get("entry.1001"));
            assertEquals("Fuerza & Movilidad Física (Ñ) — Laura Espinoza · 10/12/2026 18:30 (10 cupos disp.)", paramsFormulario.get("entry.2002"));
        } finally {
            servidor.stop(0);
        }
    }

    @Test
    void googleFormsApiClientPaginaRespuestasYRefrescaTokenAnte401() throws Exception {
        AtomicInteger llamadasPagina1 = new AtomicInteger();
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/forms/FORM-ABC/responses", exchange -> {
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            String rawQuery = exchange.getRequestURI().getRawQuery();
            Map<String, String> params = parsearQuery(rawQuery);

            if (!"Bearer token-nuevo".equals(auth)) {
                llamadasPagina1.incrementAndGet();
                byte[] err = "{\"error\":\"unauthorized\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(401, err.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(err);
                }
                return;
            }

            String json;
            if (!params.containsKey("pageToken")) {
                json = """
                        {
                          "responses": [
                            {
                              "responseId": "RESP-001",
                              "createTime": "2026-12-01T15:00:00Z",
                              "respondentEmail": "sofia.pena@correo.com",
                              "answers": {
                                "qClaseId": { "textAnswers": { "answers": [ { "value": "15" } ] } },
                                "qDetalle": { "textAnswers": { "answers": [ { "value": "Yoga - 05/12/2026 07:30" } ] } }
                              }
                            }
                          ],
                          "nextPageToken": "PAGINA_2"
                        }
                        """;
            } else if ("PAGINA_2".equals(params.get("pageToken"))) {
                json = """
                        {
                          "responses": [
                            {
                              "responseId": "RESP-002",
                              "lastSubmittedTime": "2026-12-01T15:05:00Z",
                              "respondentEmail": "andres.nunez@correo.com",
                              "answers": {
                                "qClaseId": { "textAnswers": { "answers": [ { "value": "15" } ] } }
                              }
                            }
                          ]
                        }
                        """;
            } else {
                json = "{}";
            }

            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        servidor.start();

        try {
            AtomicInteger refrescos = new AtomicInteger();
            GoogleFormsApiClient.ProveedorToken proveedor = new GoogleFormsApiClient.ProveedorToken() {
                @Override
                public String obtenerToken() {
                    return "token-expirado";
                }

                @Override
                public String refrescarToken() {
                    refrescos.incrementAndGet();
                    return "token-nuevo";
                }
            };

            String baseUrl = "http://127.0.0.1:" + servidor.getAddress().getPort();
            GoogleFormsApiClient client = new GoogleFormsApiClient(
                    baseUrl, "qClaseId", "qDetalle", proveedor, Duration.ofSeconds(5), Duration.ofSeconds(5)
            );

            List<RespuestaFormularioQr> respuestas = client.listarRespuestas("FORM-ABC");
            assertEquals(1, llamadasPagina1.get(), "Debe intentar primero con el token actual y recibir 401");
            assertEquals(1, refrescos.get(), "Debe refrescar el token una vez ante HTTP 401");
            assertEquals(2, respuestas.size(), "Debe combinar todas las páginas mediante nextPageToken");

            assertEquals("RESP-001", respuestas.get(0).responseId());
            assertEquals("sofia.pena@correo.com", respuestas.get(0).correoVerificado());
            assertEquals("15", respuestas.get(0).claseIdTexto());
            assertEquals("Yoga - 05/12/2026 07:30", respuestas.get(0).claseDetalleTexto());
            assertEquals(Instant.parse("2026-12-01T15:00:00Z"), respuestas.get(0).instanteEnvio());

            assertEquals("RESP-002", respuestas.get(1).responseId());
            assertEquals("andres.nunez@correo.com", respuestas.get(1).correoVerificado());
            assertEquals("15", respuestas.get(1).claseIdTexto());
        } finally {
            servidor.stop(0);
        }
    }

    @Test
    void googleFormsApiClientExtraeCamposDeMiembroNuevoYClaseOpcion() throws Exception {
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/forms/FORM-MEM/responses", exchange -> {
            String json = """
                    {
                      "responses": [
                        {
                          "responseId": "RESP-NEW-1",
                          "createTime": "2026-12-01T19:00:00Z",
                          "respondentEmail": "nuevo.miembro@gmail.com",
                          "answers": {
                            "qClaseOpt": { "textAnswers": { "answers": [ { "value": "6 | Spinning & Cardio Demo QR" } ] } },
                            "qNombre": { "textAnswers": { "answers": [ { "value": "Lucía Méndez" } ] } },
                            "qDoc": { "textAnswers": { "answers": [ { "value": "001-010100-0099X" } ] } },
                            "qTel": { "textAnswers": { "answers": [ { "value": "8888-9999" } ] } },
                            "qPlan": { "textAnswers": { "answers": [ { "value": "Plan Mensual" } ] } }
                          }
                        }
                      ]
                    }
                    """;
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        servidor.start();

        try {
            GoogleFormsApiClient.ProveedorToken proveedor = new GoogleFormsApiClient.ProveedorToken() {
                @Override public String obtenerToken() { return "tok"; }
                @Override public String refrescarToken() { return "tok"; }
            };
            String baseUrl = "http://127.0.0.1:" + servidor.getAddress().getPort();
            GoogleFormsApiClient client = new GoogleFormsApiClient(
                    baseUrl, "qId", "qDet", "qClaseOpt", "qNombre", "qDoc", "qTel", "qPlan",
                    proveedor, Duration.ofSeconds(5), Duration.ofSeconds(5)
            );
            List<RespuestaFormularioQr> res = client.listarRespuestas("FORM-MEM");
            assertEquals(1, res.size());
            RespuestaFormularioQr r = res.get(0);
            assertEquals("6 | Spinning & Cardio Demo QR", r.claseOpcionTexto());
            assertEquals("Lucía Méndez", r.nombreCompleto());
            assertEquals("001-010100-0099X", r.documento());
            assertEquals("8888-9999", r.telefono());
            assertEquals("Plan Mensual", r.planMembresia());
        } finally {
            servidor.stop(0);
        }
    }

    @Test
    void googleFormsApiClientLanzaErrorTemporalAnteHttp503SinExponerToken() throws Exception {
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/forms/FORM-ERR/responses", exchange -> {
            byte[] err = "Service Unavailable".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(503, err.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(err);
            }
        });
        servidor.start();

        try {
            GoogleFormsApiClient.ProveedorToken proveedor = new GoogleFormsApiClient.ProveedorToken() {
                @Override
                public String obtenerToken() {
                    return "SECRETO_BEARER_NO_MOSTRAR";
                }

                @Override
                public String refrescarToken() {
                    return "SECRETO_BEARER_NO_MOSTRAR";
                }
            };
            String baseUrl = "http://127.0.0.1:" + servidor.getAddress().getPort();
            GoogleFormsApiClient client = new GoogleFormsApiClient(
                    baseUrl, "q1", "q2", proveedor, Duration.ofSeconds(5), Duration.ofSeconds(5)
            );

            ErrorConexionGoogleFormsException ex = assertThrows(
                    ErrorConexionGoogleFormsException.class,
                    () -> client.listarRespuestas("FORM-ERR")
            );
            assertTrue(ex.getMessage().contains("503"));
            assertFalse(ex.getMessage().contains("SECRETO_BEARER_NO_MOSTRAR"));
        } finally {
            servidor.stop(0);
        }
    }

    @Test
    void googleOAuthDesktopClientRenuevaTokenExpiradoYLoReutilizaEnDisco(@TempDir Path tempDir) throws Exception {
        AtomicInteger llamadasToken = new AtomicInteger();
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/token", exchange -> {
            llamadasToken.incrementAndGet();
            String resp = "{\"access_token\":\"nuevo-access-123\",\"expires_in\":3600,\"token_type\":\"Bearer\"}";
            byte[] bytes = resp.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        servidor.start();

        try {
            String tokenUri = "http://127.0.0.1:" + servidor.getAddress().getPort() + "/token";
            Path credsPath = tempDir.resolve("creds.json");
            Path tokenPath = tempDir.resolve("token.json");

            Files.writeString(credsPath, """
                    {
                      "installed": {
                        "client_id": "demo-client-id",
                        "client_secret": "demo-client-secret",
                        "auth_uri": "https://accounts.google.com/o/oauth2/auth",
                        "token_uri": "%s"
                      }
                    }
                    """.formatted(tokenUri), StandardCharsets.UTF_8);

            // Token expirado pero con refresh_token válido
            Files.writeString(tokenPath, """
                    {
                      "access_token": "viejo-expirado",
                      "refresh_token": "refresh-valido-xyz",
                      "expires_at_epoch_sec": 100
                    }
                    """, StandardCharsets.UTF_8);

            GoogleOAuthDesktopClient oauth = new GoogleOAuthDesktopClient(
                    credsPath,
                    tokenPath,
                    HttpClient.newHttpClient(),
                    uri -> {
                        throw new AssertionError("No debería abrir el navegador si refresh_token es válido");
                    },
                    Duration.ofSeconds(5)
            );

            String primero = oauth.obtenerAccessToken();
            String segundo = oauth.obtenerAccessToken();

            assertEquals("nuevo-access-123", primero);
            assertEquals("nuevo-access-123", segundo);
            assertEquals(1, llamadasToken.get(), "La segunda llamada debe reutilizar el token vigente guardado");
            String archivoGuardado = Files.readString(tokenPath, StandardCharsets.UTF_8);
            assertNotNull(archivoGuardado);
            assertTrue(archivoGuardado.contains("nuevo-access-123"));
            assertTrue(archivoGuardado.contains("refresh-valido-xyz"), "Debe conservar el refresh_token");
        } finally {
            servidor.stop(0);
        }
    }

    private static Map<String, String> parsearQuery(String rawQuery) {
        Map<String, String> map = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return map;
        }
        for (String par : rawQuery.split("&")) {
            int idx = par.indexOf('=');
            if (idx > 0) {
                String k = URLDecoder.decode(par.substring(0, idx), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(par.substring(idx + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }
}

package org.example.titanathletics.integracion;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Cliente HTTP de solo lectura que consulta el feed CSV público de la hoja de Google Sheets
 * vinculada al Google Form de Titan Athletics.
 * Permite sincronizar respuestas reales en tiempo real desde cualquier equipo sin requerir
 * credenciales OAuth locales ni secretos en el repositorio.
 */
public class GoogleSheetsPublicoClient implements FuenteRespuestasFormulario {

    private static final Duration TIMEOUT_CONEXION_DEFECTO = Duration.ofSeconds(10);
    private static final Duration TIMEOUT_SOLICITUD_DEFECTO = Duration.ofSeconds(15);

    private static final List<DateTimeFormatter> FORMATOS_FECHA = List.of(
            DateTimeFormatter.ofPattern("d/M/yyyy H:mm:ss"),
            DateTimeFormatter.ofPattern("d/M/yyyy H:mm"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd H:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd H:mm"),
            DateTimeFormatter.ofPattern("M/d/yyyy H:mm:ss"),
            DateTimeFormatter.ofPattern("M/d/yyyy H:mm")
    );

    private final String urlCsv;
    private final HttpClient httpClient;
    private final Duration timeoutSolicitud;

    public GoogleSheetsPublicoClient(String urlCsv) {
        this(urlCsv, TIMEOUT_CONEXION_DEFECTO, TIMEOUT_SOLICITUD_DEFECTO);
    }

    public GoogleSheetsPublicoClient(String urlCsv, Duration timeoutConexion, Duration timeoutSolicitud) {
        if (urlCsv == null || urlCsv.isBlank()) {
            throw new IllegalArgumentException("La URL CSV de Google Sheets es obligatoria.");
        }
        this.urlCsv = urlCsv.trim();
        this.timeoutSolicitud = timeoutSolicitud;
        this.httpClient = HttpClientUtil.crearCliente(timeoutConexion);
    }

    @Override
    public List<RespuestaFormularioQr> listarRespuestas(String formId) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(urlCsv))
                .timeout(timeoutSolicitud)
                .header("Accept", "text/csv; charset=utf-8")
                .header("Cache-Control", "no-cache")
                .GET()
                .build();

        HttpResponse<byte[]> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ErrorConexionGoogleFormsException("La consulta de respuestas en Google Sheets fue interrumpida.", ex);
        } catch (IOException ex) {
            throw new ErrorConexionGoogleFormsException(
                    "No se pudo conectar con Google Forms/Sheets (sin internet o tiempo de espera agotado).", ex
            );
        }

        if (response.statusCode() != 200) {
            throw new ErrorConexionGoogleFormsException(
                    "Google Sheets devolvió HTTP " + response.statusCode() + " al consultar las respuestas."
            );
        }

        String contenido = new String(response.body(), StandardCharsets.UTF_8);
        String inicio = contenido.trim().toLowerCase(Locale.ROOT);
        if (inicio.startsWith("<!doctype html") || inicio.startsWith("<html")) {
            throw new ErrorConexionGoogleFormsException(
                    "La hoja de respuestas devolvió HTML en lugar de CSV. Verifique que el acceso público de solo lectura siga activo."
            );
        }

        return parsearRespuestasCsv(contenido);
    }

    /**
     * Parsea el contenido CSV (RFC 4180) de la hoja de respuestas del Google Form.
     */
    public static List<RespuestaFormularioQr> parsearRespuestasCsv(String contenidoCsv) {
        List<List<String>> filas = parsearCsv(contenidoCsv);
        if (filas.size() <= 1) {
            return List.of();
        }

        Map<String, Integer> indices = mapearEncabezados(filas.get(0));
        List<RespuestaFormularioQr> resultados = new ArrayList<>();

        for (int i = 1; i < filas.size(); i++) {
            List<String> fila = filas.get(i);
            if (esFilaVacia(fila)) {
                continue;
            }

            String marcaTemporal = obtenerCelda(fila, indices, "marcaTemporal", 0);
            String correo = obtenerCelda(fila, indices, "correo", 1);
            String claseId = obtenerCelda(fila, indices, "claseId", 2);
            String claseDetalle = obtenerCelda(fila, indices, "claseDetalle", 3);
            String claseOpcion = obtenerCelda(fila, indices, "claseOpcion", 4);
            String nombreCompleto = obtenerCelda(fila, indices, "nombreCompleto", 5);
            String documento = obtenerCelda(fila, indices, "documento", 6);
            String telefono = obtenerCelda(fila, indices, "telefono", 7);
            String planMembresia = obtenerCelda(fila, indices, "planMembresia", 8);

            // Ignora filas sin datos reales de envío (ej. encabezados repetidos o celdas residuales).
            if (vacio(marcaTemporal) && vacio(correo) && vacio(claseId) && vacio(claseOpcion)) {
                continue;
            }

            Instant instanteEnvio = parsearMarcaTemporal(marcaTemporal);
            String responseId = construirResponseId(i + 1, marcaTemporal, correo, claseId, claseOpcion, documento);

            resultados.add(new RespuestaFormularioQr(
                    responseId,
                    correo,
                    claseId,
                    claseDetalle,
                    claseOpcion,
                    nombreCompleto,
                    documento,
                    telefono,
                    planMembresia,
                    instanteEnvio
            ));
        }
        return resultados;
    }

    private static Map<String, Integer> mapearEncabezados(List<String> encabezados) {
        Map<String, Integer> mapa = new HashMap<>();
        for (int i = 0; i < encabezados.size(); i++) {
            String h = normalizarTexto(encabezados.get(i));
            if (h.contains("marca temporal") || h.contains("timestamp")) {
                mapa.putIfAbsent("marcaTemporal", i);
            } else if (h.contains("correo") || h.contains("email")) {
                mapa.putIfAbsent("correo", i);
            } else if (h.contains("id de clase") || h.equals("id")) {
                mapa.putIfAbsent("claseId", i);
            } else if (h.contains("clase seleccionada")) {
                mapa.putIfAbsent("claseDetalle", i);
            } else if (h.contains("clases disponibles") || h.contains("horario")) {
                mapa.putIfAbsent("claseOpcion", i);
            } else if (h.contains("nombre")) {
                mapa.putIfAbsent("nombreCompleto", i);
            } else if (h.contains("documento") || h.contains("cedula") || h.contains("identificacion")) {
                mapa.putIfAbsent("documento", i);
            } else if (h.contains("telefono")) {
                mapa.putIfAbsent("telefono", i);
            } else if (h.contains("plan") || h.contains("membresia")) {
                mapa.putIfAbsent("planMembresia", i);
            }
        }
        return mapa;
    }

    private static String obtenerCelda(List<String> fila, Map<String, Integer> indices, String clave, int indicePorDefecto) {
        Integer idx = indices.getOrDefault(clave, indicePorDefecto);
        if (idx == null || idx < 0 || idx >= fila.size()) {
            return null;
        }
        String valor = fila.get(idx);
        if (valor == null) {
            return null;
        }
        String limpio = valor.trim();
        return limpio.isEmpty() ? null : limpio;
    }

    private static boolean esFilaVacia(List<String> fila) {
        for (String celda : fila) {
            if (celda != null && !celda.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static boolean vacio(String texto) {
        return texto == null || texto.isBlank();
    }

    static Instant parsearMarcaTemporal(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String limpio = texto.trim();
        try {
            return Instant.parse(limpio);
        } catch (DateTimeParseException ignored) {
            // Intentamos formatos locales de Google Sheets
        }
        ZoneId zona = ZoneId.systemDefault();
        for (DateTimeFormatter fmt : FORMATOS_FECHA) {
            try {
                LocalDateTime ldt = LocalDateTime.parse(limpio, fmt);
                return ldt.atZone(zona).toInstant();
            } catch (DateTimeParseException ignored) {
                // Probar siguiente formato
            }
        }
        return null;
    }

    static String construirResponseId(
            int numeroFilaHoja,
            String marcaTemporal,
            String correo,
            String claseId,
            String claseOpcion,
            String documento
    ) {
        String semilla = numeroFilaHoja
                + "|" + safe(marcaTemporal)
                + "|" + safe(correo).toLowerCase(Locale.ROOT)
                + "|" + safe(claseId)
                + "|" + safe(claseOpcion)
                + "|" + safe(documento);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(semilla.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder("SHEET-");
            for (int i = 0; i < 12; i++) {
                hex.append(String.format("%02x", hash[i]));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible en la JVM.", ex);
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    private static String normalizarTexto(String texto) {
        if (texto == null) {
            return "";
        }
        String sinBom = texto.replace("\uFEFF", "");
        String nfd = Normalizer.normalize(sinBom, Normalizer.Form.NFD);
        return nfd.replaceAll("\\p{M}", "").trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Parser RFC 4180 ligero que respeta comillas dobles, comillas escapadas ("")
     * y saltos de línea dentro de valores entrecomillados.
     */
    static List<List<String>> parsearCsv(String contenido) {
        List<List<String>> filas = new ArrayList<>();
        if (contenido == null || contenido.isEmpty()) {
            return filas;
        }
        String texto = contenido.startsWith("\uFEFF") ? contenido.substring(1) : contenido;
        List<String> filaActual = new ArrayList<>();
        StringBuilder campo = new StringBuilder();
        boolean dentroComillas = false;

        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (dentroComillas) {
                if (c == '"') {
                    if (i + 1 < texto.length() && texto.charAt(i + 1) == '"') {
                        campo.append('"');
                        i++;
                    } else {
                        dentroComillas = false;
                    }
                } else {
                    campo.append(c);
                }
            } else {
                if (c == '"') {
                    dentroComillas = true;
                } else if (c == ',') {
                    filaActual.add(campo.toString());
                    campo.setLength(0);
                } else if (c == '\r') {
                    if (i + 1 < texto.length() && texto.charAt(i + 1) == '\n') {
                        i++;
                    }
                    filaActual.add(campo.toString());
                    campo.setLength(0);
                    filas.add(filaActual);
                    filaActual = new ArrayList<>();
                } else if (c == '\n') {
                    filaActual.add(campo.toString());
                    campo.setLength(0);
                    filas.add(filaActual);
                    filaActual = new ArrayList<>();
                } else {
                    campo.append(c);
                }
            }
        }

        if (campo.length() > 0 || !filaActual.isEmpty()) {
            filaActual.add(campo.toString());
            filas.add(filaActual);
        }
        return filas;
    }
}

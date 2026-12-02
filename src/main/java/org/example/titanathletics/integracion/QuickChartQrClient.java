package org.example.titanathletics.integracion;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Cliente HTTP asíncrono (Java 21) para QuickChart QR Code API.
 * Envía la URL completa del Google Form prerrellenado codificada como parámetro {@code text}
 * y obtiene la imagen PNG de 300x300 px.
 */
public class QuickChartQrClient {

    public static final String BASE_URL_POR_DEFECTO = "https://quickchart.io";
    public static final int TAMANO_QR_PX = 300;

    private final String baseUrl;
    private final HttpClient httpClient;
    private final Duration timeoutSolicitud;

    public QuickChartQrClient() {
        this(BASE_URL_POR_DEFECTO, Duration.ofSeconds(10), Duration.ofSeconds(15));
    }

    public QuickChartQrClient(String baseUrl, Duration timeoutConexion, Duration timeoutSolicitud) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.timeoutSolicitud = timeoutSolicitud;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(timeoutConexion)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * Construye la URL de solicitud a QuickChart codificando la URL destino completa como parámetro {@code text}.
     */
    public String construirUrlQr(String urlDestino) {
        if (urlDestino == null || urlDestino.isBlank()) {
            throw new IllegalArgumentException("La URL de destino del QR no puede estar vacía.");
        }
        String textCodificado = ConfiguracionGoogleForms.codificarComponenteUrl(urlDestino);
        return baseUrl + "/qr?text=" + textCodificado + "&size=" + TAMANO_QR_PX + "&format=png";
    }

    /**
     * Solicita la imagen PNG de forma asíncrona para no bloquear el hilo de interfaz de JavaFX.
     */
    public CompletableFuture<byte[]> generarQrPngAsync(String urlDestino) {
        String urlQuickChart = construirUrlQr(urlDestino);
        HttpRequest solicitud = HttpRequest.newBuilder(URI.create(urlQuickChart))
                .timeout(timeoutSolicitud)
                .header("Accept", "image/png")
                .GET()
                .build();

        return httpClient.sendAsync(solicitud, HttpResponse.BodyHandlers.ofByteArray())
                .thenApply(respuesta -> {
                    if (respuesta.statusCode() != 200) {
                        throw new IllegalStateException(
                                "QuickChart respondió con HTTP " + respuesta.statusCode() + " al generar el código QR."
                        );
                    }
                    byte[] bytes = respuesta.body();
                    if (!esPngValido(bytes)) {
                        throw new IllegalStateException(
                                "QuickChart no devolvió una imagen PNG válida."
                        );
                    }
                    return bytes;
                })
                .exceptionally(ex -> {
                    Throwable causa = ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
                    if (causa instanceof IllegalStateException ise) {
                        throw ise;
                    }
                    throw new IllegalStateException(
                            "No se pudo generar el código QR con QuickChart. Verifique la conexión a Internet e intente de nuevo.",
                            causa
                    );
                });
    }

    /**
     * Variante síncrona útil para pruebas automatizadas.
     */
    public byte[] generarQrPng(String urlDestino) throws IOException, InterruptedException {
        String urlQuickChart = construirUrlQr(urlDestino);
        HttpRequest solicitud = HttpRequest.newBuilder(URI.create(urlQuickChart))
                .timeout(timeoutSolicitud)
                .header("Accept", "image/png")
                .GET()
                .build();
        HttpResponse<byte[]> respuesta = httpClient.send(solicitud, HttpResponse.BodyHandlers.ofByteArray());
        if (respuesta.statusCode() != 200) {
            throw new IOException("QuickChart respondió con HTTP " + respuesta.statusCode());
        }
        byte[] bytes = respuesta.body();
        if (!esPngValido(bytes)) {
            throw new IOException("La respuesta de QuickChart no corresponde a una imagen PNG válida.");
        }
        return bytes;
    }

    public static boolean esPngValido(byte[] bytes) {
        return bytes != null
                && bytes.length > 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A;
    }
}

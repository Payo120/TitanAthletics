package org.example.titanathletics.integracion;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.net.http.HttpClient;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Construye clientes {@link HttpClient} con validación TLS estricta que combina
 * el almacén de confianza del JDK ({@code cacerts}) y, en Windows, las entidades raíz
 * del sistema operativo ({@code Windows-ROOT}) cuando está disponible.
 */
public final class HttpClientUtil {

    private HttpClientUtil() {
    }

    public static HttpClient crearCliente(Duration timeoutConexion) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(timeoutConexion)
                .followRedirects(HttpClient.Redirect.NORMAL);

        SSLContext sslContext = crearSslContextConSistema();
        if (sslContext != null) {
            builder.sslContext(sslContext);
        }
        return builder.build();
    }

    private static SSLContext crearSslContextConSistema() {
        List<X509TrustManager> managers = new ArrayList<>();
        agregarTrustManager(managers, null);

        if (System.getProperty("os.name", "").toLowerCase().contains("win")) {
            try {
                KeyStore windowsRoot = KeyStore.getInstance("Windows-ROOT");
                windowsRoot.load(null, null);
                agregarTrustManager(managers, windowsRoot);
            } catch (Exception ignored) {
                // Si el almacén nativo no está disponible, se mantiene solo el del JDK.
            }
        }

        if (managers.isEmpty()) {
            return null;
        }
        if (managers.size() == 1) {
            try {
                SSLContext ctx = SSLContext.getInstance("TLS");
                ctx.init(null, new TrustManager[]{managers.get(0)}, null);
                return ctx;
            } catch (Exception ex) {
                return null;
            }
        }

        try {
            X509TrustManager compuesto = combinarTrustManagers(managers);
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{compuesto}, null);
            return ctx;
        } catch (Exception ex) {
            return null;
        }
    }

    private static void agregarTrustManager(List<X509TrustManager> destino, KeyStore ks) {
        try {
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(ks);
            for (TrustManager tm : tmf.getTrustManagers()) {
                if (tm instanceof X509TrustManager x509) {
                    destino.add(x509);
                }
            }
        } catch (Exception ignored) {
            // Se omiten almacenes no compatibles.
        }
    }

    private static X509TrustManager combinarTrustManagers(List<X509TrustManager> managers) {
        X509Certificate[] aceptados = managers.stream()
                .flatMap(tm -> Arrays.stream(tm.getAcceptedIssuers()))
                .toArray(X509Certificate[]::new);

        return new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                CertificateException ultimoError = null;
                for (X509TrustManager tm : managers) {
                    try {
                        tm.checkClientTrusted(chain, authType);
                        return;
                    } catch (CertificateException ex) {
                        ultimoError = ex;
                    }
                }
                throw ultimoError != null ? ultimoError : new CertificateException("Certificado de cliente no confiable.");
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                CertificateException ultimoError = null;
                for (X509TrustManager tm : managers) {
                    try {
                        tm.checkServerTrusted(chain, authType);
                        return;
                    } catch (CertificateException ex) {
                        ultimoError = ex;
                    }
                }
                throw ultimoError != null ? ultimoError : new CertificateException("Certificado de servidor no confiable.");
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return aceptados;
            }
        };
    }
}

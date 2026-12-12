package org.las.log.identity.bff;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/** A loopback certificate trusted only within an isolated test or its child process. */
public final class LoopbackTls implements AutoCloseable {
    private static final String KEY = "fixture";
    static final String PASSWORD = "fixture-only";
    public static final String TRUST_PASSWORD = "changeit";
    private final Path keystore;
    private final KeyStore certificateOnly;
    private final SSLContext trust;
    private final SSLContext previousTrust;
    private final SSLSocketFactory previousSocketFactory;
    private final HttpsServer server;

    public LoopbackTls() throws Exception {
        previousTrust = SSLContext.getDefault();
        previousSocketFactory = HttpsURLConnection.getDefaultSSLSocketFactory();
        keystore = Files.createTempDirectory("laslog-oidc-tls-").resolve("loopback.p12");
        try {
            generateKeystore();
            var keys = KeyStore.getInstance(keystore.toFile(), PASSWORD.toCharArray());
            var managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            managers.init(keys, PASSWORD.toCharArray());
            var tls = SSLContext.getInstance("TLS");
            tls.init(managers.getKeyManagers(), null, null);

            certificateOnly = KeyStore.getInstance("PKCS12");
            certificateOnly.load(null, null);
            certificateOnly.setCertificateEntry(KEY, keys.getCertificate(KEY));
            var trustManagers =
                    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trustManagers.init(certificateOnly);
            trust = SSLContext.getInstance("TLS");
            trust.init(null, trustManagers.getTrustManagers(), null);

            // A new TLS connection after a timeout must not reverse-resolve a numeric
            // address to whichever unrelated alias happens to be first in the host file.
            var address = new InetSocketAddress("localhost", 0);
            if (address.isUnresolved() || !address.getAddress().isLoopbackAddress()) {
                throw new IOException("The test issuer must bind to loopback");
            }
            server = HttpsServer.create(address, 0);
            server.setHttpsConfigurator(new HttpsConfigurator(tls));
        } catch (Exception failure) {
            deleteKeystore();
            throw failure;
        }
    }

    public HttpsServer server() {
        return server;
    }

    public String origin() {
        return "https://localhost:" + server.getAddress().getPort();
    }

    SSLContext trust() {
        return trust;
    }

    Path keystore() {
        return keystore;
    }

    public void start() {
        server.start();
        // JDK HttpClient captures the default context; URLConnection caches its factory separately.
        SSLContext.setDefault(trust);
        HttpsURLConnection.setDefaultSSLSocketFactory(trust.getSocketFactory());
    }

    /** Exports only the public certificate, for isolated clients running in a child process. */
    public void exportTrustStore(Path target) throws IOException, GeneralSecurityException {
        try (var out = Files.newOutputStream(target)) {
            certificateOnly.store(out, TRUST_PASSWORD.toCharArray());
        }
    }

    private void generateKeystore() throws Exception {
        String keytool =
                System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool";
        var command =
                new ProcessBuilder(
                                Path.of(System.getProperty("java.home"), "bin", keytool).toString(),
                                "-genkeypair",
                                "-alias",
                                KEY,
                                "-keyalg",
                                "RSA",
                                "-keysize",
                                "2048",
                                "-validity",
                                "2",
                                "-dname",
                                "CN=127.0.0.1",
                                "-ext",
                                "SAN=DNS:localhost,IP:127.0.0.1",
                                "-storetype",
                                "PKCS12",
                                "-keystore",
                                keystore.toString(),
                                "-storepass",
                                PASSWORD)
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start();
        try {
            if (!command.waitFor(10, TimeUnit.SECONDS) || command.exitValue() != 0) {
                throw new IllegalStateException("Could not generate the issuer fixture TLS key");
            }
        } finally {
            command.destroyForcibly();
        }
    }

    private void deleteKeystore() throws IOException {
        Files.deleteIfExists(keystore);
        Files.deleteIfExists(keystore.getParent());
    }

    @Override
    public void close() throws IOException {
        server.stop(0);
        SSLContext.setDefault(previousTrust);
        HttpsURLConnection.setDefaultSSLSocketFactory(previousSocketFactory);
        deleteKeystore();
    }
}

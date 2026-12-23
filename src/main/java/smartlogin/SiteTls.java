package smartlogin;

import com.sun.jna.platform.win32.Crypt32Util;
import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.function.BiPredicate;
import javax.net.ssl.*;

final class SiteTls {
    private final Path directory;
    private final BiPredicate<String, String> approve;

    SiteTls(Path directory, BiPredicate<String, String> approve) {
        this.directory = directory;
        this.approve = approve;
    }

    private static String fingerprint(byte[] data) throws GeneralSecurityException {
        return String.format("%064x", new BigInteger(1, MessageDigest.getInstance("SHA-256").digest(data)));
    }

    /** Plain HTTP uses a TCP check only. A key exception applies only to the verified HTTPS site. */
    String verify(String address) throws IOException, GeneralSecurityException {
        URI uri = URI.create(address);
        if ("http".equalsIgnoreCase(uri.getScheme())) {
            try (Socket tcp = new Socket()) {
                tcp.connect(new InetSocketAddress(uri.getHost(), uri.getPort() == -1 ? 80 : uri.getPort()), 5000);
            }
            return null;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) throw new IllegalArgumentException("Unsupported scheme");
        String origin = Site.origin(uri);
        Path file = directory.resolve("cert-" + fingerprint(origin.getBytes(StandardCharsets.UTF_8)) + ".dat");
        String expected = null;
        if (Files.exists(file)) {
            String stored = new String(Crypt32Util.cryptUnprotectData(Files.readAllBytes(file)), StandardCharsets.UTF_8);
            if (!stored.startsWith(origin + "\n")) throw new CertificateException();
            expected = stored.substring(origin.length() + 1);
        }
        if (expected == null) {
            try {
                connect(uri, SSLContext.getDefault(), true);
                return null;
            } catch (SSLHandshakeException untrusted) {
                // Inspect only the certificate. There is no HTTP request before approval.
            }
        }
        PinCheck check = new PinCheck(expected);
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(null, new TrustManager[]{check}, null);
        try {
            connect(uri, tls, false);
        } catch (SSLHandshakeException e) {
            if (expected != null || check.observed == null) throw e;
            check.expected = check.observed;
            connect(uri, tls, false);
        }
        if (expected == null) {
            if (!approve.test(origin, check.observed)) throw new CertificateException("Declined");
            byte[] entry = (origin + "\n" + check.observed).getBytes(StandardCharsets.UTF_8);
            AccountStore.write(file, Crypt32Util.cryptProtectData(entry));
        }
        return check.key;
    }

    private static void connect(URI uri, SSLContext tls, boolean normalTrust) throws IOException {
        int port = uri.getPort() == -1 ? 443 : uri.getPort();
        try (Socket tcp = new Socket()) {
            tcp.connect(new InetSocketAddress(uri.getHost(), port), 5000);
            tcp.setSoTimeout(6000);
            try (SSLSocket socket = (SSLSocket) tls.getSocketFactory().createSocket(tcp, uri.getHost(), port, true)) {
                if (normalTrust) {
                    SSLParameters params = socket.getSSLParameters();
                    params.setEndpointIdentificationAlgorithm("HTTPS");
                    socket.setSSLParameters(params);
                }
                socket.startHandshake();
            }
        }
    }

    private static final class PinCheck implements X509TrustManager {
        private String expected;
        private String observed;
        private String key;

        PinCheck(String expected) { this.expected = expected; }
        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        @Override public void checkClientTrusted(X509Certificate[] chain, String auth) throws CertificateException {
            throw new CertificateException();
        }
        @Override public void checkServerTrusted(X509Certificate[] chain, String auth) throws CertificateException {
            chain[0].checkValidity();
            try {
                observed = fingerprint(chain[0].getEncoded());
                if (!observed.equals(expected)) throw new CertificateException("Unrecognized certificate");
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(chain[0].getPublicKey().getEncoded());
                key = Base64.getEncoder().encodeToString(hash);
            } catch (GeneralSecurityException e) {
                throw new CertificateException(e);
            }
        }
    }
}

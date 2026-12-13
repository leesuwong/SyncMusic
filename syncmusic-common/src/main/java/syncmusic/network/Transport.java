package syncmusic.network;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

import javax.net.ssl.*;

/**
 * Both control and binary channels use the same verified TLS policy. Plain mode is loopback only.
 */
public final class Transport {
    private static final String[] PROTOCOLS = {"TLSv1.3", "TLSv1.2"};

    private Transport() {}

    private static String setting(String name, String env, String fallback) {
        return System.getProperty(name, System.getenv().getOrDefault(env, fallback));
    }

    public static boolean plain() throws IOException {
        String mode = setting("syncmusic.transport", "SYNCMUSIC_TRANSPORT", "tls");
        if (!Set.of("tls", "plain").contains(mode))
            throw new IOException("전송 방식은 tls 또는 plain이어야 합니다.");
        return mode.equals("plain");
    }

    private static void requireLoopback(String host) throws IOException {
        if (!Set.of("localhost", "127.0.0.1", "::1", "[::1]")
                .contains(host.toLowerCase(Locale.ROOT)))
            throw new IOException("평문 연결은 명시적인 localhost 개발 모드에서만 허용됩니다.");
    }

    private static KeyStore store(String property, String env, String password)
            throws GeneralSecurityException, IOException {
        String location = setting(property, env, "");
        if (location.isBlank()) throw new IOException("TLS 저장소 경로 설정이 필요합니다: " + property);
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(Path.of(location))) {
            ks.load(in, password.toCharArray());
        }
        return ks;
    }

    private static SSLContext serverContext() throws IOException {
        try {
            String password =
                    setting(
                            "syncmusic.tls.keyStorePassword",
                            "SYNCMUSIC_TLS_KEYSTORE_PASSWORD",
                            "");
            if (password.isBlank()) throw new IOException("서버 TLS 키 저장소 비밀번호가 필요합니다.");
            var km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            km.init(
                    store("syncmusic.tls.keyStore", "SYNCMUSIC_TLS_KEYSTORE", password),
                    password.toCharArray());
            var context = SSLContext.getInstance("TLS");
            context.init(km.getKeyManagers(), null, new SecureRandom());
            return context;
        } catch (GeneralSecurityException e) {
            throw new IOException("서버 TLS 키 저장소를 확인하세요.", e);
        }
    }

    private static SSLContext clientContext() throws IOException {
        try {
            String password =
                    setting(
                            "syncmusic.tls.trustStorePassword",
                            "SYNCMUSIC_TLS_TRUSTSTORE_PASSWORD",
                            "");
            var tm = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            String publicCertificate =
                    setting("syncmusic.tls.certificate", "SYNCMUSIC_TLS_CERTIFICATE", "");
            if (publicCertificate.isBlank()) {
                tm.init(store("syncmusic.tls.trustStore", "SYNCMUSIC_TLS_TRUSTSTORE", password));
            } else {
                // Explicit public certificate pinning, with normal PKIX/SAN/expiry validation.
                KeyStore trusted = KeyStore.getInstance("PKCS12");
                trusted.load(null, null);
                try (InputStream in = Files.newInputStream(Path.of(publicCertificate))) {
                    var certificate =
                            java.security.cert.CertificateFactory.getInstance("X.509")
                                    .generateCertificate(in);
                    ((java.security.cert.X509Certificate) certificate).checkValidity();
                    trusted.setCertificateEntry("syncmusic", certificate);
                }
                tm.init(trusted);
            }
            var context = SSLContext.getInstance("TLS");
            context.init(null, tm.getTrustManagers(), new SecureRandom());
            return context;
        } catch (GeneralSecurityException e) {
            throw new IOException("클라이언트 TLS 신뢰 저장소를 확인하세요.", e);
        }
    }

    public static ServerSocket listen(String host, int port) throws IOException {
        ServerSocket socket;
        if (plain()) {
            requireLoopback(host);
            socket = new ServerSocket();
        } else {
            var ssl =
                    (SSLServerSocket) serverContext().getServerSocketFactory().createServerSocket();
            ssl.setEnabledProtocols(PROTOCOLS);
            socket = ssl;
        }
        try {
            socket.bind(new InetSocketAddress(host, port));
            return socket;
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    public static Socket connect(String host, int port, int timeout) throws IOException {
        boolean plain = plain();
        if (plain) requireLoopback(host);
        Socket socket = plain ? new Socket() : clientContext().getSocketFactory().createSocket();
        try {
            socket.connect(new InetSocketAddress(host, port), 5000);
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(timeout);
            if (socket instanceof SSLSocket ssl) {
                ssl.setEnabledProtocols(PROTOCOLS);
                SSLParameters parameters = ssl.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                ssl.setSSLParameters(parameters);
                ssl.setSoTimeout(5000);
                ssl.startHandshake();
                try {
                    for (var certificate : ssl.getSession().getPeerCertificates())
                        ((java.security.cert.X509Certificate) certificate).checkValidity();
                } catch (java.security.cert.CertificateException e) {
                    throw new SSLHandshakeException("서버 인증서의 유효기간을 확인하세요.");
                }
                ssl.setSoTimeout(timeout);
            }
            return socket;
        } catch (IOException | RuntimeException e) {
            socket.close();
            throw e;
        }
    }

    public static void handshake(Socket socket) throws IOException {
        if (socket instanceof SSLSocket ssl) {
            int timeout = socket.getSoTimeout();
            ssl.setSoTimeout(5000);
            ssl.startHandshake();
            ssl.setSoTimeout(timeout);
        } else if (!socket.getInetAddress().isLoopbackAddress())
            throw new IOException("외부 평문 연결은 허용하지 않습니다.");
    }
}

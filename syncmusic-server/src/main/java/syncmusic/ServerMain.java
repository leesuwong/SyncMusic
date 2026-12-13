package syncmusic;

import java.net.*;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;

public final class ServerMain {
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 5555;
        String bind = args.length > 1 ? args[1] : "0.0.0.0";
        MusicServer server;
        try {
            server = new MusicServer(bind, port);
        } catch (java.io.IOException e) {
            System.err.println("서버 시작 실패: " + e.getMessage());
            System.err.println("DB 설정, schema.sql 실행 여부, 포트 사용 여부를 확인하세요.");
            System.exit(1);
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        int diagnostics =
                Integer.parseInt(
                        System.getenv().getOrDefault("SYNCMUSIC_DIAGNOSTICS_PORT", "9090"));
        try {
            server.metrics().start(diagnostics);
        } catch (java.io.IOException e) {
            server.close();
            throw e;
        }
        System.out.println(
                "Local diagnostics: http://127.0.0.1:" + server.metrics().port() + "/metrics");
        System.out.println(
                "SyncMusic TCP server: " + bind + ":" + server.port() + " (Ctrl+C to stop)");
        System.out.println(
                "Music bytes: MySQL LONGBLOB -> authenticated TCP file transfer -> client cache.");
        System.out.println("File transfer TCP port: " + server.filePort());
        System.out.println("Online music: Audius HTTPS streaming; metadata only in MySQL.");
        System.out.println(
                "Rooms enabled. Share an address below with friends on the same network:");
        if (listenerAddressIsWildcard(bind)) {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback()) continue;
                for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress())
                        System.out.println(
                                "  client.cmd "
                                        + address.getHostAddress()
                                        + " "
                                        + server.port()
                                        + "  ["
                                        + nic.getDisplayName()
                                        + "]");
                }
            }
        } else System.out.println("  client.cmd " + bind + " " + server.port());
        System.out.println("Same PC: client.cmd localhost " + server.port());
        System.out.println(
                "Allow TCP "
                        + server.port()
                        + " and "
                        + server.filePort()
                        + " on the server PC. MySQL access is server-only.");
        new CountDownLatch(1).await();
    }

    private static boolean listenerAddressIsWildcard(String bind) throws UnknownHostException {
        return InetAddress.getByName(bind).isAnyLocalAddress();
    }
}

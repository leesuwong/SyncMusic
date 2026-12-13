package syncmusic.online;

import com.sun.net.httpserver.*;

import java.io.*;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** JavaFX 17의 HTTPS/길이 없는 MP3 응답 호환용 루프백 중계. 음악을 디스크에 저장하지 않습니다. */
public final class AudioStreamProxy implements AutoCloseable {
    private record Stream(URI uri, long length) {}

    private final HttpClient client =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(8))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();
    private final HttpServer server;
    private final ExecutorService workers =
            new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16));
    private final Map<String, Stream> streams = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Set<InputStream> active = ConcurrentHashMap.newKeySet();
    private final String token = UUID.randomUUID().toString();
    private volatile boolean closed;

    public AudioStreamProxy() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 8);
        server.setExecutor(workers);
        server.createContext("/" + token + "/", this::handle);
        server.start();
    }

    public synchronized String source(String remote) throws IOException {
        if (closed) throw new IOException("인터넷 재생 연결이 종료됐습니다.");
        URI uri = URI.create(remote);
        if (!"https".equals(uri.getScheme())) throw new IOException("HTTPS 오디오만 지원합니다.");
        try {
            HttpResponse<InputStream> response =
                    client.send(
                            HttpRequest.newBuilder(uri)
                                    .timeout(Duration.ofSeconds(20))
                                    .header("Range", "bytes=0-0")
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofInputStream());
            long length;
            try (InputStream in = response.body()) {
                String range = response.headers().firstValue("Content-Range").orElse("");
                if (response.statusCode() != 206 || !range.matches("bytes 0-0/[0-9]+"))
                    throw new IOException("음원이 구간 스트리밍을 지원하지 않습니다.");
                length = Long.parseLong(range.substring(range.lastIndexOf('/') + 1));
                if (length < 1) throw new IOException("비어 있는 음원입니다.");
            }
            String key = UUID.randomUUID() + ".mp3";
            if (closed) throw new IOException("인터넷 재생 연결이 종료됐습니다.");
            synchronized (streams) {
                streams.put(key, new Stream(uri, length));
                while (streams.size() > 8) streams.remove(streams.keySet().iterator().next());
            }
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/" + token + "/" + key;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("음원 연결이 취소됐습니다.", e);
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String key = exchange.getRequestURI().getPath().substring(("/" + token + "/").length());
            Stream stream = streams.get(key);
            if (stream == null || closed) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            String method = exchange.getRequestMethod();
            if (!method.equals("GET") && !method.equals("HEAD")) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            var headers = exchange.getResponseHeaders();
            headers.set("Content-Type", "audio/mpeg");
            headers.set("Accept-Ranges", "bytes");
            headers.set("Cache-Control", "no-store");
            if (method.equals("HEAD")) {
                headers.set("Content-Length", Long.toString(stream.length()));
                exchange.sendResponseHeaders(200, -1);
                return;
            }
            String range = exchange.getRequestHeaders().getFirst("Range");
            if (range != null && !range.matches("bytes=(?:[0-9]+-[0-9]*|-[0-9]+)")) {
                exchange.sendResponseHeaders(416, -1);
                return;
            }
            HttpResponse<InputStream> upstream;
            try {
                upstream =
                        client.send(
                                HttpRequest.newBuilder(stream.uri())
                                        .timeout(Duration.ofSeconds(30))
                                        .header("Range", range == null ? "bytes=0-" : range)
                                        .GET()
                                        .build(),
                                HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                exchange.sendResponseHeaders(503, -1);
                return;
            } catch (IOException e) {
                exchange.sendResponseHeaders(502, -1);
                return;
            }
            InputStream input = upstream.body();
            active.add(input);
            try (input) {
                if (upstream.statusCode() != 206) {
                    exchange.sendResponseHeaders(upstream.statusCode() == 416 ? 416 : 502, -1);
                    return;
                }
                String returnedRange = upstream.headers().firstValue("Content-Range").orElse("");
                java.util.regex.Matcher match =
                        java.util.regex.Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)")
                                .matcher(returnedRange);
                if (!match.matches()) {
                    exchange.sendResponseHeaders(502, -1);
                    return;
                }
                long length = Long.parseLong(match.group(2)) - Long.parseLong(match.group(1)) + 1;
                if (range != null) headers.set("Content-Range", returnedRange);
                exchange.sendResponseHeaders(range == null ? 200 : 206, length);
                try (OutputStream out = exchange.getResponseBody()) {
                    byte[] buffer = new byte[65536];
                    while (length > 0 && !closed) {
                        int n = input.read(buffer, 0, (int) Math.min(buffer.length, length));
                        if (n < 0) break;
                        out.write(buffer, 0, n);
                        length -= n;
                    }
                }
            } finally {
                active.remove(input);
            }
        }
    }

    public void close() {
        closed = true;
        server.stop(0);
        workers.shutdownNow();
        streams.clear();
        for (InputStream input : active)
            try {
                input.close();
            } catch (IOException ignored) {
            }
    }
}

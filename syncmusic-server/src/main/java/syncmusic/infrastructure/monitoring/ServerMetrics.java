package syncmusic.infrastructure.monitoring;

import com.sun.net.httpserver.HttpServer;

import io.micrometer.core.instrument.*;
import io.micrometer.core.instrument.binder.jvm.*;
import io.micrometer.core.instrument.binder.system.*;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/**
 * Local diagnostics contain metrics only: never tokens, account names, passwords or chat bodies.
 */
public final class ServerMetrics implements AutoCloseable {
    public final MeterRegistry registry = new SimpleMeterRegistry();
    private final JvmGcMetrics gc = new JvmGcMetrics();
    private HttpServer http;
    private ExecutorService httpThreads;

    public ServerMetrics() {
        new JvmMemoryMetrics().bindTo(registry);
        new JvmThreadMetrics().bindTo(registry);
        new ClassLoaderMetrics().bindTo(registry);
        new ProcessorMetrics().bindTo(registry);
        new UptimeMetrics().bindTo(registry);
        gc.bindTo(registry);
    }

    public void request(String type, long started, boolean failed) {
        // Names are restricted to letters and known command categories to avoid attacker-created
        // tags.
        String category =
                Set.of(
                                        "CHAT",
                                        "LOGIN",
                                        "REGISTER",
                                        "PLAY",
                                        "PAUSE",
                                        "SEEK",
                                        "READY",
                                        "ADD_SONG",
                                        "RANKINGS",
                                        "HOME")
                                .contains(type)
                        ? type
                        : "OTHER";
        io.micrometer.core.instrument.Timer.builder("syncmusic.request")
                .tag("command", category)
                .publishPercentiles(0.95, 0.99)
                .register(registry)
                .record(System.nanoTime() - started, TimeUnit.NANOSECONDS);
        if (failed) registry.counter("syncmusic.errors", "command", category).increment();
    }

    public void start(int port) throws IOException {
        if (http != null) throw new IllegalStateException("Diagnostics already started");
        http = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 8);
        httpThreads =
                new ThreadPoolExecutor(1, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16));
        http.setExecutor(httpThreads);
        http.createContext(
                "/health",
                exchange -> {
                    byte[] bytes = "{\"status\":\"UP\"}".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (var out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                });
        http.createContext(
                "/metrics",
                exchange -> {
                    List<Map<String, Object>> data = new ArrayList<>();
                    for (Meter meter : registry.getMeters())
                        for (Measurement measurement : meter.measure()) {
                            double value = measurement.getValue();
                            if (Double.isFinite(value))
                                data.add(
                                        Map.of(
                                                "name",
                                                meter.getId().getName(),
                                                "tags",
                                                meter.getId().getTags().toString(),
                                                "statistic",
                                                measurement.getStatistic().name(),
                                                "value",
                                                value));
                        }
                    byte[] bytes =
                            new com.fasterxml.jackson.databind.ObjectMapper()
                                    .writeValueAsBytes(data);
                    exchange.getResponseHeaders()
                            .set("Content-Type", "application/json; charset=utf-8");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (var out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                });
        http.start();
    }

    public int port() {
        return http == null ? 0 : http.getAddress().getPort();
    }

    public void close() {
        if (http != null) http.stop(0);
        if (httpThreads != null) httpThreads.shutdownNow();
        gc.close();
        registry.close();
    }
}

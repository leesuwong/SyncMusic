package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import syncmusic.infrastructure.monitoring.ServerMetrics;

class MetricsTest {
    @Test
    void localDiagnosticsExposeMeasuredRequestsWithoutMessageContent() throws Exception {
        try (var metrics = new ServerMetrics()) {
            metrics.request("CHAT", System.nanoTime() - 1000000, false);
            metrics.request("untrusted-name", System.nanoTime(), true);
            metrics.start(0);
            var client = java.net.http.HttpClient.newHttpClient();
            var response =
                    client.send(
                            java.net.http.HttpRequest.newBuilder(
                                            java.net.URI.create(
                                                    "http://127.0.0.1:"
                                                            + metrics.port()
                                                            + "/metrics"))
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertTrue(response.body().contains("syncmusic.request"));
            assertFalse(response.body().contains("untrusted-name"));
            assertTrue(response.body().contains("jvm.memory"));
            assertEquals(
                    1,
                    metrics.registry
                            .get("syncmusic.request")
                            .tag("command", "CHAT")
                            .timer()
                            .count());
        }
    }
}

package syncmusic.online;

import com.fasterxml.jackson.databind.*;

import syncmusic.model.Song;

import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Duration;
import java.util.*;

/** 공개 API 스트리밍만 사용합니다. 결제/팔로우 제한곡과 API 재생 금지곡은 제외합니다. */
public final class AudiusClient {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(8))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();
    private static final String API = "https://api.audius.co/v1";

    public record Result(Song song,String cover){}
    private JsonNode get(String path) throws IOException {
        try {
            HttpResponse<String> r =
                    HTTP.send(
                            HttpRequest.newBuilder(URI.create(API + path))
                                    .timeout(Duration.ofSeconds(20))
                                    .header("Accept", "application/json")
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) throw failure(r.statusCode());
            return JSON.readTree(r.body()).path("data");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Audius 요청이 취소됐습니다.", e);
        }
    }

    public List<Song> search(String query) throws IOException {
        return results(query).stream().map(Result::song).toList();
    }
    public List<Result> results(String query) throws IOException {
        if (query == null || query.isBlank() || query.strip().length() > 120)
            throw new IllegalArgumentException("검색어를 1~120자로 입력하세요.");
        JsonNode rows =
                get(
                        "/tracks/search?query="
                                + URLEncoder.encode(query.strip(), StandardCharsets.UTF_8)
                                + "&limit=30&app_name=SyncMusic");
        List<Result> result = new ArrayList<>();
        for (JsonNode row : rows) {
            try {
                result.add(new Result(parse(row),row.path("artwork").path("480x480").asText("")));
            } catch (IllegalArgumentException unavailable) {
            }
        }
        return List.copyOf(result);
    }

    public Song track(String id) throws IOException {
        checkId(id);
        JsonNode data = get("/tracks/" + id + "?app_name=SyncMusic");
        if (data.isArray()) data = data.path(0);
        return parse(data);
    }

    public static Song parse(JsonNode n) {
        String id = n.path("id").asText();
        checkId(id);
        if (!n.path("is_streamable").asBoolean(false)
                || !n.path("is_available").asBoolean(false)
                || !n.path("access").path("stream").asBoolean(false)
                || n.path("is_delete").asBoolean(false)
                || n.path("is_unlisted").asBoolean(false)
                || n.path("is_gated").asBoolean(false)
                || !n.path("stream_conditions").isMissingNode()
                        && !n.path("stream_conditions").isNull())
            throw new IllegalArgumentException("공개 API 재생을 허용한 곡만 사용할 수 있습니다.");
        try {
            String hash =
                    HexFormat.of()
                            .formatHex(
                                    MessageDigest.getInstance("SHA-256")
                                            .digest(
                                                    ("audius:" + id)
                                                            .getBytes(StandardCharsets.UTF_8)));
            Song song =
                    new Song(
                            0,
                            shorten(n.path("title").asText(), 160),
                            shorten(n.path("user").path("name").asText(), 100),
                            "audius-" + id + ".mp3",
                            hash,
                            n.path("duration").asLong() * 1000,
                            0,
                            "audio/mpeg",
                            "AUDIUS",
                            id);
            song.validate();
            return song;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public String streamUrl(String id) throws IOException {
        // 매 재생마다 게시자의 최신 공개/스트리밍 설정을 확인합니다.
        track(id);
        URI uri = URI.create(API + "/tracks/" + id + "/stream?app_name=SyncMusic");
        try {
            for (int i = 0; i < 6; i++) {
                if (!"https".equals(uri.getScheme())
                        || uri.getHost() == null
                        || uri.getUserInfo() != null)
                    throw new IOException("Audius 스트림 주소가 올바르지 않습니다.");
                // HEAD와 GET의 이동 주소가 다른 노드가 있어 실제 GET의 최종 CDN 주소를 확인합니다.
                HttpResponse<java.io.InputStream> r =
                        HTTP.send(
                                HttpRequest.newBuilder(uri)
                                        .timeout(Duration.ofSeconds(20))
                                        .header("Range", "bytes=0-0")
                                        .GET()
                                        .build(),
                                HttpResponse.BodyHandlers.ofInputStream());
                r.body().close();
                if (r.statusCode() >= 300 && r.statusCode() < 400) {
                    uri =
                            uri.resolve(
                                    r.headers()
                                            .firstValue("Location")
                                            .orElseThrow(() -> new IOException("스트림 주소가 없습니다.")));
                } else if (r.statusCode() == 200 || r.statusCode() == 206) {
                    String type = r.headers().firstValue("Content-Type").orElse("");
                    if (!type.startsWith("audio/") && !type.startsWith("application/octet-stream"))
                        throw new IOException("재생 가능한 오디오 응답이 아닙니다.");
                    return uri.toString();
                } else throw failure(r.statusCode());
            }
            throw new IOException("스트림 주소 이동 횟수를 초과했습니다.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("스트림 연결이 취소됐습니다.", e);
        }
    }

    private static void checkId(String id) {
        if (id == null || !id.matches("[A-Za-z0-9]{1,32}"))
            throw new IllegalArgumentException("Audius 곡 ID가 올바르지 않습니다.");
    }

    private static String shorten(String s, int length) {
        s = s.replaceAll("\\s+", " ").strip();
        return s.length() > length ? s.substring(0, length) : s;
    }

    private static IOException failure(int status) {
        return new IOException(
                status == 429
                        ? "Audius 요청이 많습니다. 잠시 후 다시 시도하세요."
                        : "Audius 연결 실패 (HTTP " + status + ")");
    }
}

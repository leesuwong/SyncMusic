package syncmusic.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.slf4j.LoggerFactory;

public final class VerificationMail implements EmailService.Mailer {
    private final SmtpMail smtp;
    private final String key, from;
    private final HttpClient client;
    private final ObjectMapper mapper = new ObjectMapper();
    private final boolean enabled;

    public VerificationMail(Map<String,String> env, boolean enabled) {
        this.enabled = enabled;
        key = env.getOrDefault("BREVO_API_KEY", "").strip();
        from = env.getOrDefault("SYNC_MAIL_FROM", "").strip();
        smtp = new SmtpMail(env);
        client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    public boolean configured() {
        if (!enabled) return false;
        if (key.isEmpty()) return smtp.configured();
        try { return !EmailService.email(from).isBlank(); }
        catch (IllegalArgumentException e) { return false; }
    }

    public void send(String email, String code) throws Exception {
        if (!configured()) throw new IllegalStateException("Mail is not configured");
        if (key.isEmpty()) { smtp.send(email, code); return; }
        var payload = Map.of(
            "sender", Map.of("name","SyncMusic","email",from),
            "to", List.of(Map.of("email",email)),
            "subject","SyncMusic 이메일 인증",
            "textContent","SyncMusic 인증번호는 " + code + " 입니다. 5분 안에 입력하세요.\n직접 요청하지 않았다면 이 메일을 무시하세요. 인증번호를 다른 사람에게 알려주지 마세요.");
        var request = HttpRequest.newBuilder(URI.create("https://api.brevo.com/v3/smtp/email"))
            .timeout(Duration.ofSeconds(12))
            .header("api-key",key).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(payload))).build();
        try {
            int status = client.send(request,HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status < 200 || status >= 300) throw new IOException("Delivery rejected");
        } catch (IOException e) {
            LoggerFactory.getLogger(VerificationMail.class).warn("Verification email delivery failed. Check provider status and sender settings.");
            throw e;
        }
    }
}

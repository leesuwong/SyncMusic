package syncmusic.auth;

import jakarta.mail.*;
import jakarta.mail.internet.*;

import java.util.*;

/** SMTP credentials never leave the server. Certificate and hostname validation stay enabled. */
public final class SmtpMail implements EmailService.Mailer {
    private final Map<String, String> env;

    public SmtpMail(Map<String, String> env) {
        this.env = Map.copyOf(env);
    }

    public boolean configured() {
        return List.of(
                        "SYNCMUSIC_SMTP_HOST",
                        "SYNCMUSIC_SMTP_USER",
                        "SYNCMUSIC_SMTP_PASSWORD",
                        "SYNCMUSIC_SMTP_FROM")
                .stream()
                .allMatch(k -> !env.getOrDefault(k, "").isBlank());
    }

    public void send(String email, String code) throws Exception {
        if (!configured()) throw new IllegalStateException("SMTP is not configured");
        String mode = env.getOrDefault("SYNCMUSIC_SMTP_MODE", "starttls");
        if (!Set.of("starttls", "ssl").contains(mode))
            throw new IllegalArgumentException("SMTP TLS mode required");
        Properties p = new Properties();
        p.setProperty("mail.smtp.host", env.get("SYNCMUSIC_SMTP_HOST"));
        p.setProperty(
                "mail.smtp.port",
                env.getOrDefault("SYNCMUSIC_SMTP_PORT", mode.equals("ssl") ? "465" : "587"));
        p.setProperty("mail.smtp.auth", "true");
        p.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        p.setProperty("mail.smtp.connectiontimeout", "5000");
        p.setProperty("mail.smtp.timeout", "5000");
        p.setProperty("mail.smtp.writetimeout", "5000");
        p.setProperty("mail.smtp.ssl.enable", Boolean.toString(mode.equals("ssl")));
        p.setProperty("mail.smtp.starttls.enable", Boolean.toString(mode.equals("starttls")));
        p.setProperty("mail.smtp.starttls.required", Boolean.toString(mode.equals("starttls")));
        Session session =
                Session.getInstance(
                        p,
                        new Authenticator() {
                            protected PasswordAuthentication getPasswordAuthentication() {
                                return new PasswordAuthentication(
                                        env.get("SYNCMUSIC_SMTP_USER"),
                                        env.get("SYNCMUSIC_SMTP_PASSWORD"));
                            }
                        });
        session.setDebug(false);
        MimeMessage message = new MimeMessage(session);
        message.setFrom(new InternetAddress(env.get("SYNCMUSIC_SMTP_FROM")));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(email, true));
        message.setSubject("SyncMusic 이메일 인증", "UTF-8");
        message.setText("인증번호: " + code + "\n5분 이내에 입력하세요. 요청하지 않았다면 이 메일을 무시하세요.", "UTF-8");
        Transport.send(message);
    }
}

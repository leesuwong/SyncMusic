package syncmusic.auth;

import syncmusic.db.UserDAO;
import syncmusic.model.*;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.*;

import javax.crypto.*;
import javax.crypto.spec.SecretKeySpec;

/** Short-lived, bounded, server-only verification state. Restart invalidates outstanding proofs. */
public final class EmailService implements AutoCloseable {
    private final java.util.concurrent.ThreadPoolExecutor delivery =
            new java.util.concurrent.ThreadPoolExecutor(
                    2,
                    2,
                    0,
                    java.util.concurrent.TimeUnit.SECONDS,
                    new java.util.concurrent.ArrayBlockingQueue<>(32),
                    r -> {
                        var t = new Thread(r, "verification-mail");
                        t.setDaemon(true);
                        return t;
                    });

    public void close() {
        delivery.shutdownNow();
        synchronized (this) {
            codes.clear();
            grants.clear();
        }
    }

    public interface Mailer {
        void send(String email, String code) throws Exception;
    }

    private static final String GENERIC = "입력한 정보가 일치하면 인증번호가 발송됩니다. 메일함을 확인하세요.";

    private record Challenge(
            String purpose,
            String username,
            String email,
            long user,
            byte[] digest,
            long expiry,
            int attempts) {}

    private static void checkTerms(EmailAction a){
        if(!"review-2026-12-16".equals(a.termsVersion())||!a.privacyRead())
            throw new IllegalArgumentException("이용약관과 개인정보처리방침을 확인하세요.");
    }
    private record Grant(String purpose, String username, String email, long user, long expiry) {}

    private final Map<String, Challenge> codes = new HashMap<>();
    private final Map<String, Grant> grants = new HashMap<>();
    private final Map<String, String> latest = new HashMap<>();
    private final Map<String, Long> cooldown = new HashMap<>();
    private final Map<String, ArrayDeque<Long>> sends = new HashMap<>();
    private final UserDAO users;
    private final Mailer mail;
    private final byte[] secret;
    private final LongSupplier clock;
    private final LongConsumer revoked;
    private final SecureRandom random = new SecureRandom();

    public EmailService(
            UserDAO users, Mailer mail, byte[] secret, LongSupplier clock, LongConsumer revoked) {
        if (secret.length < 32)
            throw new IllegalArgumentException("HMAC key must have at least 32 bytes");
        this.users = users;
        this.mail = mail;
        this.secret = secret.clone();
        this.clock = clock;
        this.revoked = revoked;
    }

    private String nonce() {
        byte[] b = new byte[32];
        random.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private byte[] digest(String value) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(secret, "HmacSHA256"));
            return m.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private String key(String value) {
        return HexFormat.of().formatHex(digest(value));
    }

    public static String email(String value) {
        String e = Objects.toString(value, "").strip().toLowerCase(Locale.ROOT);
        if (e.length() > 254
                || !e.matches(
                        "[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?\\.[A-Za-z]{2,63}"))
            throw new IllegalArgumentException("이메일 형식을 확인하세요.");
        return e;
    }

    public synchronized EmailResult handle(EmailAction a, UserInfo authenticated) throws Exception {
        long now = clock.getAsLong();
        codes.values().removeIf(c -> c.expiry < now);
        grants.values().removeIf(g -> g.expiry < now);
        if (a == null) throw new IllegalArgumentException("요청을 확인하세요.");
        if ("REQUEST".equals(a.action())) {
            if ("REGISTER".equals(a.purpose())) checkTerms(a);
            if (!Set.of("REGISTER", "RESET", "ENROLL").contains(a.purpose()))
                throw new IllegalArgumentException("요청을 확인하세요.");
            String username = Objects.toString(a.username(), "").strip(), email = email(a.email());
            if (!username.matches("[a-zA-Z0-9_.-]{3,32}"))
                throw new IllegalArgumentException("아이디 형식을 확인하세요.");
            long user = 0;
            if (a.purpose().equals("ENROLL")) {
                if (authenticated == null || !authenticated.username().equals(username))
                    throw new IllegalArgumentException("로그인 후 본인 확인이 필요합니다.");
                user = users.login(username, a.password()).id();
                if (user != authenticated.id())
                    throw new IllegalArgumentException("본인 확인에 실패했습니다.");
            }
            if (a.purpose().equals("RESET")) user = users.verifiedUser(username, email);
            String identity =
                    key(a.purpose() + ":" + username.toLowerCase(Locale.ROOT) + ":" + email);
            cooldown.entrySet().removeIf(e -> e.getValue() < now - 3600000);
            sends.entrySet()
                    .removeIf(
                            e -> e.getValue().isEmpty() || e.getValue().peekLast() < now - 3600000);
            latest.entrySet().removeIf(e -> !codes.containsKey(e.getValue()));
            if (codes.size() >= 10000 || grants.size() >= 10000 || sends.size() >= 10000)
                throw new IllegalArgumentException("잠시 후 다시 시도하세요.");
            long retry = cooldown.getOrDefault(identity, 0L);
            if (now < retry)
                return new EmailResult(false, "재발송은 60초 후 가능합니다.", null, null, 0, retry);
            var sent = sends.computeIfAbsent(identity, k -> new ArrayDeque<>());
            while (!sent.isEmpty() && sent.peekFirst() < now - 3600000) sent.removeFirst();
            if (sent.size() >= 5) throw new IllegalArgumentException("요청이 많습니다. 나중에 다시 시도하세요.");
            sent.addLast(now);
            cooldown.put(identity, now + 60000);
            String old = latest.remove(identity);
            if (old != null) codes.remove(old);
            final long owner = user;
            grants.values()
                    .removeIf(g ->
                            g.purpose.equals(a.purpose())
                                    && g.username.equals(username)
                                    && g.email.equals(email));
            String id = nonce(), code = String.format(Locale.ROOT, "%06d", random.nextInt(1000000));
            codes.put(
                    id,
                    new Challenge(
                            a.purpose(),
                            username,
                            email,
                            user,
                            digest(id + ":" + code),
                            now + 300000,
                            0));
            latest.put(identity, id);
            try {
                delivery.execute(() -> {
                    try {
                        if (!a.purpose().equals("RESET") || owner > 0) mail.send(email, code);
                    } catch (Exception ignored) {
                        synchronized (this) {
                            codes.remove(id);
                        }
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException ignored) {
                codes.remove(id);
            }
            return new EmailResult(true, GENERIC, id, null, now + 300000, now + 60000);
        }
        if ("VERIFY".equals(a.action())) {
            var c = codes.get(a.challenge());
            if (c == null || c.expiry <= now || c.attempts >= 5)
                throw new IllegalArgumentException("인증번호를 확인하거나 다시 요청하세요.");
            if (c.purpose.equals("ENROLL")
                    && (authenticated == null || authenticated.id() != c.user))
                throw new IllegalArgumentException("본인 확인이 필요합니다.");
            boolean valid =
                    a.code() != null
                            && a.code().matches("[0-9]{6}")
                            && MessageDigest.isEqual(
                                    c.digest, digest(a.challenge() + ":" + a.code()))
                            && (!c.purpose.equals("RESET") || c.user > 0);
            if (!valid) {
                codes.put(
                        a.challenge(),
                        new Challenge(
                                c.purpose,
                                c.username,
                                c.email,
                                c.user,
                                c.digest,
                                c.expiry,
                                c.attempts + 1));
                throw new IllegalArgumentException("인증번호를 확인하거나 다시 요청하세요.");
            }
            codes.remove(a.challenge());
            String token = nonce();
            grants.put(key(token), new Grant(c.purpose, c.username, c.email, c.user, now + 120000));
            return new EmailResult(true, "인증이 완료되었습니다.", null, token, now + 120000, 0);
        }
        if ("FINISH".equals(a.action())) {
            var g = grants.remove(key(Objects.toString(a.grant(), "")));
            if (g == null || g.expiry <= now) throw new IllegalArgumentException("인증을 다시 진행하세요.");
            switch (g.purpose) {
                case "REGISTER" -> {
                    checkTerms(a);
                    PasswordPolicy.validate(a.password());
                    if (a.nickname() == null
                            || a.nickname().isBlank()
                            || !a.nickname().matches("[^\\p{Cntrl}]{1,24}"))
                        throw new IllegalArgumentException("닉네임은 1~24자입니다.");
                    try {
                        users.registerVerified(g.username, a.password(), a.nickname(), g.email,a.termsVersion());
                    } catch (IllegalArgumentException ignored) {
                        /* Uniform completion does not reveal an existing account. */
                    }
                }
                case "RESET" -> {
                    PasswordPolicy.validate(a.password());
                    users.resetPassword(g.user, g.email, a.password());
                    codes.values().removeIf(c -> c.user == g.user);
                    grants.values().removeIf(v -> v.user == g.user);
                    revoked.accept(g.user);
                }
                case "ENROLL" -> {
                    if (authenticated == null || authenticated.id() != g.user)
                        throw new IllegalArgumentException("본인 확인이 필요합니다.");
                    users.verifyEmail(g.user, g.email);
                }
                default -> throw new IllegalArgumentException("요청을 확인하세요.");
            }
            return new EmailResult(true, "요청 처리가 완료되었습니다. 로그인 화면에서 계속하세요.", null, null, 0, 0);
        }
        throw new IllegalArgumentException("요청을 확인하세요.");
    }
}

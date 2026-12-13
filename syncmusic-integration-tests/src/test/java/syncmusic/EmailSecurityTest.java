package syncmusic;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import syncmusic.auth.EmailService;
import syncmusic.model.*;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

@EnabledIfSystemProperty(named = "syncmusic.mysql", matches = "true")
class EmailSecurityTest {
    TestDatabase db;
    EmailService service;
    BlockingQueue<String> mail;
    AtomicLong clock, revoked;

    @BeforeEach
    void setup() throws Exception {
        db = new TestDatabase();
        db.reset();
        mail = new LinkedBlockingQueue<>();
        clock = new AtomicLong(System.currentTimeMillis());
        revoked = new AtomicLong();
        service =
                new EmailService(
                        db.store.userAccounts(),
                        (email, code) -> mail.add(code),
                        new byte[32],
                        clock::get,
                        revoked::set);
    }

    @AfterEach
    void close() {
        service.close();
        db.db.close();
    }

    EmailResult request(
            String purpose, String username, String email, String password, UserInfo user)
            throws Exception {
        return service.handle(
                new EmailAction(
                        "REQUEST", purpose, username, email, null, null, password, null, null),
                user);
    }

    EmailResult verify(String id, String code, UserInfo user) throws Exception {
        return service.handle(
                new EmailAction("VERIFY", null, null, null, code, null, null, null, id), user);
    }

    EmailResult finish(String grant, String password, UserInfo user) throws Exception {
        return service.handle(
                new EmailAction("FINISH", null, null, null, null, grant, password, "새 사용자", null),
                user);
    }

    String delivered() throws Exception {
        String code = mail.poll(3, TimeUnit.SECONDS);
        assertNotNull(code);
        assertTrue(code.matches("[0-9]{6}"));
        return code;
    }

    @Test
    void existingUserEnrollsOnlyWithAuthenticatedPasswordProof() throws Exception {
        var user = db.store.register("old_user", "Existing9!", "기존 사용자");
        var unverified = request("RESET", "old_user", "user@example.test", null, null);
        assertTrue(unverified.ok());
        assertNull(mail.poll(150, TimeUnit.MILLISECONDS));
        assertThrows(
                IllegalArgumentException.class,
                () -> request("ENROLL", "old_user", "user@example.test", "Existing9!", null));
        assertThrows(
                IllegalArgumentException.class,
                () -> request("ENROLL", "old_user", "user@example.test", "wrong", user));
        var sent = request("ENROLL", "old_user", "user@example.test", "Existing9!", user);
        var proof = verify(sent.challenge(), delivered(), user);
        finish(proof.grant(), null, user);
        assertEquals(
                user.id(), db.store.userAccounts().verifiedUser("old_user", "user@example.test"));
        assertEquals(user.id(), db.store.login("old_user", "Existing9!").id());
    }

    @Test
    void resetIsOneUseAndRevokesSessionsWithoutLeakingIdentity() throws Exception {
        var user =
                db.store
                        .userAccounts()
                        .registerVerified("reset_user", "Existing9!", "사용자", "reset@example.test");
        var old = db.store.sessions().issue(user.id());
        var real = request("RESET", "reset_user", "reset@example.test", null, null);
        String code = delivered();
        var missing = request("RESET", "missing_user", "reset@example.test", null, null);
        assertEquals(real.message(), missing.message());
        assertEquals(real.ok(), missing.ok());
        var proof = verify(real.challenge(), code, null);
        assertThrows(IllegalArgumentException.class, () -> verify(real.challenge(), code, null));
        finish(proof.grant(), "NewPassword9!", null);
        assertEquals(user.id(), revoked.get());
        assertEquals(user.id(), db.store.login("reset_user", "NewPassword9!").id());
        assertThrows(
                IllegalArgumentException.class, () -> db.store.login("reset_user", "Existing9!"));
        assertThrows(IllegalArgumentException.class, () -> db.store.sessions().rotate(old.token()));
        assertThrows(
                IllegalArgumentException.class, () -> finish(proof.grant(), "Another9!", null));
    }

    @Test
    void attemptLimitExpiryResendAndGrantExpiryAreEnforced() throws Exception {
        db.store
                .userAccounts()
                .registerVerified("limits_user", "Existing9!", "사용자", "limits@example.test");
        var first = request("RESET", "limits_user", "limits@example.test", null, null);
        String old = delivered();
        assertFalse(request("RESET", "limits_user", "limits@example.test", null, null).ok());
        String wrong = old.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++)
            assertThrows(
                    IllegalArgumentException.class, () -> verify(first.challenge(), wrong, null));
        assertThrows(IllegalArgumentException.class, () -> verify(first.challenge(), old, null));
        clock.addAndGet(61000);
        var next = request("RESET", "limits_user", "limits@example.test", null, null);
        String valid = delivered();
        assertThrows(IllegalArgumentException.class, () -> verify(first.challenge(), old, null));
        var grant = verify(next.challenge(), valid, null);
        clock.addAndGet(120001);
        assertThrows(
                IllegalArgumentException.class, () -> finish(grant.grant(), "NewPassword9!", null));
        var expired = request("RESET", "limits_user", "limits@example.test", null, null);
        String exp = delivered();
        clock.addAndGet(300001);
        assertThrows(IllegalArgumentException.class, () -> verify(expired.challenge(), exp, null));
        for (int i = 0; i < 2; i++) {
            request("RESET", "limits_user", "limits@example.test", null, null);
            delivered();
            clock.addAndGet(61000);
        }
        assertThrows(
                IllegalArgumentException.class,
                () -> request("RESET", "limits_user", "limits@example.test", null, null));
    }

    @Test
    void verifiedRegistrationUsesExistingHashAndRejectsTokenReplay() throws Exception {
        var sent = request("REGISTER", "new_user", "new@example.test", null, null);
        var proof = verify(sent.challenge(), delivered(), null);
        assertTrue(finish(proof.grant(), "ValidPassword9!", null).ok());
        var user = db.store.login("new_user", "ValidPassword9!");
        assertEquals(
                user.id(), db.store.userAccounts().verifiedUser("new_user", "new@example.test"));
        assertThrows(
                IllegalArgumentException.class,
                () -> finish(proof.grant(), "ValidPassword9!", null));
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.validate("short"));
        assertThrows(
                IllegalArgumentException.class,
                () -> EmailService.email("bad\r\nBcc: attacker@example.test"));
        assertEquals(0, db.scalar("SELECT COUNT(*) FROM play_history"));
    }
}

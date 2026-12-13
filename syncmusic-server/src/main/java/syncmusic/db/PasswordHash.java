package syncmusic.db;

import java.security.*;
import java.util.*;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** 사용자 비밀번호는 무작위 salt와 PBKDF2 해시로만 저장합니다. */
public final class PasswordHash {
    private static final int ITERATIONS = 600_000;

    private static byte[] derive(String password, byte[] salt, int iterations)
            throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    public static String create(String password) {
        syncmusic.model.PasswordPolicy.validate(password);
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        try {
            return "pbkdf2-sha256:"
                    + ITERATIONS
                    + ":"
                    + Base64.getEncoder().encodeToString(salt)
                    + ":"
                    + Base64.getEncoder().encodeToString(derive(password, salt, ITERATIONS));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("비밀번호 해시를 생성하지 못했습니다.", e);
        }
    }

    public static boolean needsUpgrade(String stored) {
        try {
            return Integer.parseInt(stored.split(":")[1]) < ITERATIONS;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static boolean verify(String password, String stored) {
        if (password == null || stored == null || password.length() > 128) return false;
        try {
            String[] p = stored.split(":");
            if (p.length != 4 || !p[0].equals("pbkdf2-sha256")) return false;
            int iterations = Integer.parseInt(p[1]);
            if (iterations < 100_000 || iterations > 1_000_000) return false;
            return MessageDigest.isEqual(
                    Base64.getDecoder().decode(p[3]),
                    derive(password, Base64.getDecoder().decode(p[2]), iterations));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }
}

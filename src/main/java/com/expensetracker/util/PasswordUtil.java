package com.expensetracker.util;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

/**
 * Password hashing.
 *
 * Modern format (what we write today):
 *     pbkdf2$&lt;iterations&gt;$&lt;base64(salt)&gt;$&lt;base64(hash)&gt;
 *
 * Why PBKDF2 instead of plain SHA-256:
 *   - SHA-256 is *fast* (billions/sec on a GPU). A leaked DB cracks quickly.
 *   - PBKDF2 deliberately runs the hash many thousands of times, turning each
 *     guess into ~tens of milliseconds. Same idea as bcrypt/scrypt/argon2,
 *     but PBKDF2 is in the JDK so we don't need to add a dependency.
 *   - The iteration count is stored INSIDE the hash, so future code can raise
 *     the cost without breaking existing accounts.
 *
 * Legacy format we still accept on verify (older rows in the DB):
 *     &lt;base64(salt)&gt;:&lt;base64(sha256(salt || password))&gt;
 */
public final class PasswordUtil {

    private static final SecureRandom RANDOM = new SecureRandom();

    // PBKDF2 parameters
    private static final String  PBKDF2_ALGO       = "PBKDF2WithHmacSHA256";
    private static final int     PBKDF2_ITERATIONS = 150_000;
    private static final int     PBKDF2_KEY_BITS   = 256;
    private static final int     SALT_BYTES        = 16;
    private static final String  PBKDF2_PREFIX     = "pbkdf2$";

    private PasswordUtil() { }

    /** Hash a fresh password using the current (PBKDF2) scheme. */
    public static String hash(String rawPassword) {
        if (rawPassword == null) {
            throw new IllegalArgumentException("password cannot be null");
        }

        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);

        byte[] hash = pbkdf2(rawPassword.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS);

        Base64.Encoder b64 = Base64.getEncoder();
        return PBKDF2_PREFIX
                + PBKDF2_ITERATIONS + "$"
                + b64.encodeToString(salt) + "$"
                + b64.encodeToString(hash);
    }

    /**
     * Verify a password against either the current PBKDF2 format or the
     * legacy salted-SHA-256 format. Old accounts keep working; new accounts
     * (and future re-hashes) use PBKDF2.
     */
    public static boolean verify(String rawPassword, String stored) {
        if (rawPassword == null || stored == null) return false;

        if (stored.startsWith(PBKDF2_PREFIX)) {
            return verifyPbkdf2(rawPassword, stored);
        }
        return verifyLegacySha256(rawPassword, stored);
    }

    // ----- PBKDF2 -----------------------------------------------------------

    private static boolean verifyPbkdf2(String rawPassword, String stored) {
        // stored = "pbkdf2$<iters>$<salt>$<hash>"
        String[] parts = stored.split("\\$");
        if (parts.length != 4) return false;
        try {
            int iters = Integer.parseInt(parts[1]);
            byte[] salt     = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            byte[] actual   = pbkdf2(rawPassword.toCharArray(), salt, iters, expected.length * 8);
            return MessageDigest.isEqual(expected, actual);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static byte[] pbkdf2(char[] password, byte[] salt, int iterations, int keyBits) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, keyBits);
        try {
            return SecretKeyFactory.getInstance(PBKDF2_ALGO).generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            // PBKDF2WithHmacSHA256 is part of every standard JDK. If it's
            // missing the JVM is broken — there's nothing we can recover from.
            throw new IllegalStateException("PBKDF2 not available", e);
        } finally {
            spec.clearPassword();
        }
    }

    // ----- Legacy verify only (kept so existing rows still log in) ----------

    private static boolean verifyLegacySha256(String rawPassword, String stored) {
        String[] parts = stored.split(":");
        if (parts.length != 2) return false;
        try {
            byte[] salt     = Base64.getDecoder().decode(parts[0]);
            byte[] expected = Base64.getDecoder().decode(parts[1]);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt);
            byte[] actual = md.digest(rawPassword.getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(expected, actual);
        } catch (IllegalArgumentException | NoSuchAlgorithmException ex) {
            return false;
        }
    }
}

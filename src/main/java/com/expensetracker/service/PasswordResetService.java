package com.expensetracker.service;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.User;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stub password-reset implementation.
 *
 * Real production flow would email a unique link to the registered address.
 * Since this is a learning project with no SMTP, we generate the token,
 * store its hash in memory with a 30-minute expiry, and return the raw token
 * back to the caller (the forgot-password servlet displays it on the page).
 *
 * Key security choices, even at "stub" quality:
 *   - tokens are 32 cryptographically random bytes (Base64 URL-safe)
 *   - only the SHA-256 of the token is stored, never the raw value
 *     -> a memory dump leak does not reveal usable tokens
 *   - tokens expire after 30 minutes and are single-use
 *   - requestToken returns the raw token only once; subsequent calls
 *     for the same user invalidate the previous one
 *   - lookup-by-email never reveals whether the email exists - callers
 *     should display the same UI either way
 */
public class PasswordResetService {

    /** How long a fresh reset token stays valid. */
    public static final Duration TOKEN_TTL = Duration.ofMinutes(30);

    private static final SecureRandom RNG = new SecureRandom();

    private final UserService userService;
    private final Map<String, Entry> tokens = new ConcurrentHashMap<>();

    public PasswordResetService(UserService userService) {
        this.userService = userService;
    }

    /**
     * If the email matches a real user, generates a fresh token, replaces any
     * outstanding token for that user, and returns the raw token.
     * Returns Optional.empty() when the email is unknown - the caller MUST
     * still show the same "if your email exists, a link has been sent" UI.
     */
    public Optional<String> requestToken(String email) throws DatabaseException {
        Optional<User> maybe = userService.findByEmail(email);
        if (maybe.isEmpty()) return Optional.empty();
        int userId = maybe.get().getUserId();

        // Invalidate any earlier token for this user.
        tokens.entrySet().removeIf(e -> e.getValue().userId == userId);

        String raw = newRawToken();
        String hash = sha256(raw);
        tokens.put(hash, new Entry(userId, Instant.now().plus(TOKEN_TTL)));
        return Optional.of(raw);
    }

    /**
     * Looks up the user behind a token without consuming it. Used by the
     * reset form to render a valid page or 404 before showing the inputs.
     */
    public Optional<Integer> peek(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) return Optional.empty();
        Entry e = tokens.get(sha256(rawToken));
        if (e == null)                            return Optional.empty();
        if (e.expiresAt.isBefore(Instant.now())) { tokens.remove(sha256(rawToken)); return Optional.empty(); }
        return Optional.of(e.userId);
    }

    /**
     * Validates the token, sets the new password, and consumes the token.
     * Returns the user id whose password was changed.
     */
    public int resetWithToken(String rawToken, String newPassword)
            throws InvalidInputException, DatabaseException {

        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidInputException("Missing reset token");
        }
        String hash = sha256(rawToken);
        Entry e = tokens.get(hash);
        if (e == null || e.expiresAt.isBefore(Instant.now())) {
            tokens.remove(hash);
            throw new InvalidInputException("This reset link is invalid or has expired");
        }

        userService.changePassword(e.userId, newPassword);
        tokens.remove(hash);   // single-use
        return e.userId;
    }

    // -- internals -----------------------------------------------------------

    private static String newRawToken() {
        byte[] buf = new byte[32];
        RNG.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] out = md.digest(s.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(out);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static final class Entry {
        final int userId;
        final Instant expiresAt;
        Entry(int userId, Instant expiresAt) {
            this.userId = userId;
            this.expiresAt = expiresAt;
        }
    }
}

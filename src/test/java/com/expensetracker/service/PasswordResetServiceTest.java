package com.expensetracker.service;

import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.User;
import com.expensetracker.testfakes.InMemoryUserDAO;
import com.expensetracker.util.PasswordUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the password-reset stub end-to-end against in-memory storage.
 *
 * Properties under test (and why each matters):
 *   - unknown email returns Optional.empty()        -> caller still shows
 *                                                       a neutral UI; no
 *                                                       account enumeration
 *   - valid token resets the password               -> happy path works
 *   - token is single-use                           -> replay attack guard
 *   - peek with bad token returns empty             -> reset form 404s
 *   - requesting a second token invalidates the first
 *                                                   -> "I just clicked again"
 *                                                       UX without expanding
 *                                                       the attack window
 *   - new password must still pass validation       -> can't bypass min length
 *                                                       by going through reset
 */
class PasswordResetServiceTest {

    private InMemoryUserDAO dao;
    private UserService users;
    private PasswordResetService resets;

    @BeforeEach
    void setUp() throws Exception {
        dao = new InMemoryUserDAO();
        users = new UserService(dao);
        resets = new PasswordResetService(users);
        users.register("alice", "alice@example.com", "OldPass99");
    }

    @Test
    void requestTokenForUnknownEmailReturnsEmpty() throws Exception {
        assertEquals(Optional.empty(),
                resets.requestToken("nobody@nowhere.example"));
    }

    @Test
    void requestTokenForKnownEmailReturnsRawToken() throws Exception {
        Optional<String> t = resets.requestToken("alice@example.com");
        assertTrue(t.isPresent(), "should issue a token for a real email");
        assertFalse(t.get().isBlank(), "token must not be blank");
    }

    @Test
    void peekReturnsUserIdForValidToken() throws Exception {
        String raw = resets.requestToken("alice@example.com").orElseThrow();
        Optional<Integer> uid = resets.peek(raw);
        assertTrue(uid.isPresent());
        assertEquals(1, uid.get());     // alice was the first/only insert
    }

    @Test
    void peekReturnsEmptyForBogusToken() {
        assertEquals(Optional.empty(), resets.peek("totally-fake-token"));
        assertEquals(Optional.empty(), resets.peek(""));
        assertEquals(Optional.empty(), resets.peek(null));
    }

    @Test
    void resetWithValidTokenChangesThePassword() throws Exception {
        String raw = resets.requestToken("alice@example.com").orElseThrow();
        int uid = resets.resetWithToken(raw, "NewPass99");

        assertEquals(1, uid);
        User reloaded = dao.findById(1).orElseThrow();
        assertTrue(PasswordUtil.verify("NewPass99", reloaded.getPasswordHash()));
        assertFalse(PasswordUtil.verify("OldPass99", reloaded.getPasswordHash()));
    }

    @Test
    void tokenIsSingleUse() throws Exception {
        String raw = resets.requestToken("alice@example.com").orElseThrow();
        resets.resetWithToken(raw, "NewPass99");

        // Second use must be rejected even with the right password.
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> resets.resetWithToken(raw, "AnotherPass"));
        assertTrue(ex.getMessage().toLowerCase().contains("invalid"));
    }

    @Test
    void requestingAFreshTokenInvalidatesTheOldOne() throws Exception {
        String first  = resets.requestToken("alice@example.com").orElseThrow();
        String second = resets.requestToken("alice@example.com").orElseThrow();
        assertNotEquals(first, second);

        assertEquals(Optional.empty(), resets.peek(first),
                "first token should be invalidated when a fresh one is issued");
        assertTrue(resets.peek(second).isPresent());
    }

    @Test
    void resetStillEnforcesPasswordPolicy() throws Exception {
        String raw = resets.requestToken("alice@example.com").orElseThrow();
        // Below min length - same rule InputValidator enforces on register.
        assertThrows(InvalidInputException.class,
                () -> resets.resetWithToken(raw, "x"));
    }

    @Test
    void blankTokenIsRejectedImmediately() {
        assertThrows(InvalidInputException.class,
                () -> resets.resetWithToken("",   "NewPass99"));
        assertThrows(InvalidInputException.class,
                () -> resets.resetWithToken(null, "NewPass99"));
    }
}

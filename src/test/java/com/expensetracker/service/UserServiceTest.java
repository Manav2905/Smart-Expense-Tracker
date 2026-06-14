package com.expensetracker.service;

import com.expensetracker.exception.AuthenticationException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.User;
import com.expensetracker.testfakes.InMemoryUserDAO;
import com.expensetracker.util.PasswordUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pure unit tests for UserService against an in-memory DAO.
 *
 * Goal: prove the business rules (validation, dup-check, hashed storage,
 * generic auth error message) work without touching SQL Server.
 */
class UserServiceTest {

    private InMemoryUserDAO dao;
    private UserService svc;

    @BeforeEach
    void setUp() {
        dao = new InMemoryUserDAO();
        svc = new UserService(dao);
    }

    @Test
    void registerHashesPasswordAndAssignsId() throws Exception {
        User u = svc.register("alice", "alice@example.com", "secret123");

        assertNotNull(u.getUserId(), "id should be assigned by the DAO");
        assertNotEquals("secret123", u.getPasswordHash(),
                "raw password must never be stored");
        assertTrue(PasswordUtil.verify("secret123", u.getPasswordHash()),
                "stored hash must verify against the original password");
    }

    @Test
    void registerRejectsShortPassword() {
        assertThrows(InvalidInputException.class,
                () -> svc.register("bob", "bob@example.com", "x"));
    }

    @Test
    void registerRejectsDuplicateUsername() throws Exception {
        svc.register("carol", "carol@example.com", "secret123");
        InvalidInputException ex = assertThrows(InvalidInputException.class,
                () -> svc.register("carol", "different@example.com", "another1"));
        assertTrue(ex.getMessage().toLowerCase().contains("already exists"));
    }

    @Test
    void loginReturnsTheStoredUserOnGoodCredentials() throws Exception {
        svc.register("dave", "dave@example.com", "good-pass");
        User u = svc.login("dave", "good-pass");
        assertEquals("dave", u.getUsername());
    }

    @Test
    void loginFailsGenericallyOnWrongPassword() throws Exception {
        svc.register("eve", "eve@example.com", "good-pass");
        AuthenticationException ex = assertThrows(AuthenticationException.class,
                () -> svc.login("eve", "WRONG"));
        // The message must NOT reveal whether the user exists - "Invalid credentials"
        // is the canonical wording across both wrong-username and wrong-password.
        assertEquals("Invalid credentials", ex.getMessage());
    }

    @Test
    void loginFailsGenericallyOnUnknownUser() {
        AuthenticationException ex = assertThrows(AuthenticationException.class,
                () -> svc.login("ghost", "anything"));
        assertEquals("Invalid credentials", ex.getMessage(),
                "unknown username and bad password must share the same message " +
                "to prevent account enumeration");
    }

    @Test
    void changePasswordReplacesTheStoredHash() throws Exception {
        User u = svc.register("frank", "frank@example.com", "first-pw1");
        String originalHash = u.getPasswordHash();

        svc.changePassword(u.getUserId(), "second-pw2");

        User reloaded = svc.findById(u.getUserId()).orElseThrow();
        assertNotEquals(originalHash, reloaded.getPasswordHash());
        assertTrue(PasswordUtil.verify("second-pw2", reloaded.getPasswordHash()));
        assertFalse(PasswordUtil.verify("first-pw1", reloaded.getPasswordHash()));
    }

    @Test
    void setAdminPersistsTheFlag() throws Exception {
        User u = svc.register("gina", "gina@example.com", "secret123");
        assertFalse(u.isAdmin(), "new accounts start non-admin");

        svc.setAdmin(u.getUserId(), true);
        assertTrue(svc.findById(u.getUserId()).orElseThrow().isAdmin());

        svc.setAdmin(u.getUserId(), false);
        assertFalse(svc.findById(u.getUserId()).orElseThrow().isAdmin());
    }
}

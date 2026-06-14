package com.expensetracker.service;

import com.expensetracker.dao.UserDAO;
import com.expensetracker.exception.AuthenticationException;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.User;
import com.expensetracker.util.AppConfig;
import com.expensetracker.util.InputValidator;
import com.expensetracker.util.PasswordUtil;

import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;
import java.util.Base64;

/**
 * Business operations around user accounts: register and authenticate.
 *
 * The DAO is injected through the constructor (constructor injection),
 * not created inside this class. That keeps UserService testable - a test
 * can pass in a fake / mock UserDAO without touching the database.
 */
public class UserService {

    private static final SecureRandom RNG = new SecureRandom();

    private final UserDAO userDAO;

    public UserService(UserDAO userDAO) {
        this.userDAO = userDAO;
    }

    /**
     * Validates the inputs, ensures username/email are unique, hashes the
     * password and persists the user. The returned User has its id populated.
     */
    public User register(String username, String email, String rawPassword)
            throws InvalidInputException, DatabaseException {

        InputValidator.requireUsername(username);
        InputValidator.requirePassword(rawPassword);
        String normalizedEmail = InputValidator.normalizeEmail(email);
        InputValidator.requireAllowedEmailDomain(
            normalizedEmail,
            AppConfig.get("auth.allowedEmailDomains", ""));

        if (userDAO.existsByUsernameOrEmail(username, normalizedEmail)) {
            throw new InvalidInputException(
                    "An account with this username or email already exists");
        }

        User user = new User(username, normalizedEmail, PasswordUtil.hash(rawPassword));
        userDAO.insert(user);
        return user;
    }

    /**
     * Returns the matched user or throws AuthenticationException.
     * The error message is intentionally generic to avoid telling an attacker
     * whether the username exists or the password was wrong.
     */
    public User login(String username, String rawPassword)
            throws InvalidInputException, AuthenticationException, DatabaseException {

        InputValidator.requireNonBlank(username, "Username");
        InputValidator.requireNonBlank(rawPassword, "Password");

        User user = userDAO.findByUsername(username)
                .orElseThrow(() -> new AuthenticationException("Invalid credentials"));

        if (!PasswordUtil.verify(rawPassword, user.getPasswordHash())) {
            throw new AuthenticationException("Invalid credentials");
        }
        return user;
    }

    // ---------------- admin / maintenance helpers ----------------

    public List<User> listAll() throws DatabaseException {
        return userDAO.listAll();
    }

    public Optional<User> findById(int userId) throws DatabaseException {
        return userDAO.findById(userId);
    }

    public Optional<User> findByEmail(String email) throws DatabaseException {
        if (email == null) return Optional.empty();
        try {
            return userDAO.findByEmail(InputValidator.normalizeEmail(email));
        } catch (InvalidInputException e) {
            return Optional.empty();
        }
    }

    /**
     * Google OAuth login: find an existing account by verified email or create
     * a new local user record the first time that Google email signs in.
     */
    public User loginOrRegisterGoogle(String email, String displayName)
            throws InvalidInputException, DatabaseException, AuthenticationException {
        String normalizedEmail = InputValidator.normalizeEmail(email);
        InputValidator.requireAllowedEmailDomain(
                normalizedEmail,
                AppConfig.get("auth.allowedEmailDomains", ""));

        Optional<User> existing = userDAO.findByEmail(normalizedEmail);
        if (existing.isPresent()) {
            return existing.get();
        }

        boolean autoCreate = Boolean.parseBoolean(AppConfig.get("auth.google.autoCreate", "false"));
        if (!autoCreate) {
            throw new AuthenticationException("No account exists for this Google email");
        }

        String username = buildUniqueUsername(displayName, normalizedEmail);
        User user = new User(username, normalizedEmail, PasswordUtil.hash(randomSecret()));
        userDAO.insert(user);
        return user;
    }

    public void setAdmin(int userId, boolean admin) throws DatabaseException {
        userDAO.setAdmin(userId, admin);
    }

    /**
     * Re-hashes and stores a new password. The caller has already
     * authorized the change (current-password check, or valid reset token).
     */
    public void changePassword(int userId, String newRawPassword)
            throws InvalidInputException, DatabaseException {
        InputValidator.requirePassword(newRawPassword);
        userDAO.updatePassword(userId, PasswordUtil.hash(newRawPassword));
    }

    private String buildUniqueUsername(String displayName, String normalizedEmail)
            throws DatabaseException {
        String local = normalizedEmail.substring(0, normalizedEmail.indexOf('@'));
        String preferred = sanitizeUsername(displayName);
        String fallback = sanitizeUsername(local);
        String base = preferred.isBlank() ? fallback : preferred;
        if (base.isBlank()) {
            base = "user";
        }
        if (base.length() < 3) {
            base = (base + "user").substring(0, 4);
        }
        if (base.length() > 24) {
            base = base.substring(0, 24);
        }

        String candidate = base;
        int i = 1;
        while (userDAO.findByUsername(candidate).isPresent()) {
            String suffix = Integer.toString(i++);
            int maxBase = Math.max(3, 32 - suffix.length());
            String trimmed = base.length() > maxBase ? base.substring(0, maxBase) : base;
            candidate = trimmed + suffix;
            if (i > 5000) {
                throw new DatabaseException("Could not allocate unique username for Google sign-in");
            }
        }
        return candidate;
    }

    private static String sanitizeUsername(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase().replaceAll("[^a-z0-9._-]", "_");
        s = s.replaceAll("_+", "_");
        if (s.startsWith(".")) s = "u" + s;
        if (s.startsWith("-")) s = "u" + s;
        if (s.isBlank()) return "";
        return s;
    }

    private static String randomSecret() {
        byte[] b = new byte[24];
        RNG.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
}

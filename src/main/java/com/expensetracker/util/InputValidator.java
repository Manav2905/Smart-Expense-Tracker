package com.expensetracker.util;

import com.expensetracker.exception.InvalidInputException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

/**
 * Common input checks used by the service layer. Each helper throws
 * InvalidInputException with a user-friendly message rather than returning
 * boolean — the caller usually wants to abort the operation, not branch.
 */
public final class InputValidator {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private InputValidator() {
    }

    public static void requireNonBlank(String value, String fieldName)
            throws InvalidInputException {
        if (value == null || value.trim().isEmpty()) {
            throw new InvalidInputException(fieldName + " cannot be empty");
        }
    }

    public static void requireUsername(String username) throws InvalidInputException {
        requireNonBlank(username, "Username");
        if (username.length() < 3 || username.length() > 50) {
            throw new InvalidInputException("Username must be 3-50 characters long");
        }
    }

    public static void requireEmail(String email) throws InvalidInputException {
        requireNonBlank(email, "Email");
        String normalized = email.trim();
        if (!EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new InvalidInputException("Invalid email format: " + email);
        }

        // Reject obvious malformed addresses that a permissive regex still accepts.
        int at = normalized.indexOf('@');
        String localPart = normalized.substring(0, at);
        String domainPart = normalized.substring(at + 1);
        if (localPart.startsWith(".") || localPart.endsWith(".")
                || domainPart.startsWith(".") || domainPart.endsWith(".")
                || localPart.contains("..") || domainPart.contains("..")) {
            throw new InvalidInputException("Invalid email format: " + email);
        }
    }

    public static String normalizeEmail(String email) throws InvalidInputException {
        requireEmail(email);
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public static void requireAllowedEmailDomain(String email, String allowedDomainsCsv)
            throws InvalidInputException {
        if (allowedDomainsCsv == null || allowedDomainsCsv.isBlank()) {
            return;
        }

        Set<String> allowed = Arrays.stream(allowedDomainsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        if (allowed.isEmpty()) {
            return;
        }

        String normalized = normalizeEmail(email);
        int at = normalized.indexOf('@');
        String domain = normalized.substring(at + 1);
        if (!allowed.contains(domain)) {
            throw new InvalidInputException(
                    "Registration allowed only for approved email domains");
        }
    }

    public static void requirePassword(String password) throws InvalidInputException {
        requireNonBlank(password, "Password");
        if (password.length() < 6) {
            throw new InvalidInputException("Password must be at least 6 characters");
        }
    }

    public static void requirePositiveAmount(BigDecimal amount) throws InvalidInputException {
        if (amount == null) {
            throw new InvalidInputException("Amount is required");
        }
        if (amount.signum() <= 0) {
            throw new InvalidInputException("Amount must be greater than zero");
        }
    }

    public static void requireNotFuture(LocalDate date) throws InvalidInputException {
        if (date == null) {
            throw new InvalidInputException("Date is required");
        }
        if (date.isAfter(LocalDate.now())) {
            throw new InvalidInputException("Date cannot be in the future");
        }
    }
}

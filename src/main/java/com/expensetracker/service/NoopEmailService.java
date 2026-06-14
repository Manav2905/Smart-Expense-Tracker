package com.expensetracker.service;

/**
 * Safe fallback when SMTP is not configured.
 */
public class NoopEmailService implements EmailService {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public void sendPasswordResetEmail(String toEmail, String resetUrl, long ttlMinutes) {
        // Intentionally no-op.
    }
}

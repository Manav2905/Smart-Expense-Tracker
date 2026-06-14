package com.expensetracker.service;

/**
 * Outbound mail contract used by auth flows.
 */
public interface EmailService {

    boolean isEnabled();

    void sendPasswordResetEmail(String toEmail, String resetUrl, long ttlMinutes) throws Exception;
}

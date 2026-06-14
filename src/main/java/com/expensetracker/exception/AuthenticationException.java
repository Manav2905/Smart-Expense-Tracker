package com.expensetracker.exception;

/**
 * Thrown when login credentials don't match any user record.
 * Kept distinct from UserNotFoundException so we can log auth failures
 * separately and avoid leaking which field was wrong (security best
 * practice — never tell the attacker "wrong password" vs "no such user").
 */
public class AuthenticationException extends ExpenseTrackerException {

    public AuthenticationException(String message) {
        super(message);
    }
}

package com.expensetracker.exception;

/**
 * Thrown by the service / validation layer when user-supplied input
 * does not satisfy a business rule (empty username, negative amount,
 * malformed email, etc.).
 */
public class InvalidInputException extends ExpenseTrackerException {

    public InvalidInputException(String message) {
        super(message);
    }
}

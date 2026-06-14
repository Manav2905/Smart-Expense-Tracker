package com.expensetracker.exception;

/**
 * Thrown when a database operation fails — connection issue, SQL error,
 * constraint violation, etc. Always wraps the underlying SQLException so
 * the original cause is preserved for logging while keeping JDBC details
 * out of the upper layers.
 */
public class DatabaseException extends ExpenseTrackerException {

    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }

    public DatabaseException(String message) {
        super(message);
    }
}

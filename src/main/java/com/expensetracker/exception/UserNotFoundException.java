package com.expensetracker.exception;

/**
 * Thrown when a lookup by id / username / email finds nothing in the DB.
 * Used by login and by any operation that needs an existing user record.
 */
public class UserNotFoundException extends ExpenseTrackerException {

    public UserNotFoundException(String message) {
        super(message);
    }
}

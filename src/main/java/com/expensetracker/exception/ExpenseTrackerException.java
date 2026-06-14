package com.expensetracker.exception;

/**
 * Base class for every checked exception thrown by this application.
 *
 * Having one common parent lets calling code either:
 *   - catch a specific subtype (UserNotFoundException, ...) when it wants
 *     to react differently, or
 *   - catch ExpenseTrackerException for a generic "something we did failed"
 *     handler at the top of the call stack.
 */
public class ExpenseTrackerException extends Exception {

    public ExpenseTrackerException(String message) {
        super(message);
    }

    public ExpenseTrackerException(String message, Throwable cause) {
        super(message, cause);
    }
}

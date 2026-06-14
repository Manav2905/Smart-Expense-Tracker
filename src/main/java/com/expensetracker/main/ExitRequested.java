package com.expensetracker.main;

/**
 * Signals that the user closed standard input (Ctrl-Z / EOF).
 * Used to unwind the menu loop cleanly without showing a stack trace.
 *
 * Unchecked because it is a control-flow signal, not a "real" error —
 * we don't want every method to declare it.
 */
class ExitRequested extends RuntimeException {
}

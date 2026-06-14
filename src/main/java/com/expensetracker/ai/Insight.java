package com.expensetracker.ai;

/**
 * A single bullet point of spending insight, e.g.
 *   "Food is up 32% versus last month."
 *
 * Kept as a tiny value object instead of a String so the UI can later
 * style HIGH severity items differently (Phase 5 servlets / web view).
 */
public record Insight(Severity severity, String message) {

    public enum Severity { INFO, WARN, ALERT }

    public static Insight info(String message)  { return new Insight(Severity.INFO,  message); }
    public static Insight warn(String message)  { return new Insight(Severity.WARN,  message); }
    public static Insight alert(String message) { return new Insight(Severity.ALERT, message); }
}

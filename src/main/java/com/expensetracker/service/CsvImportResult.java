package com.expensetracker.service;

import java.util.List;

/**
 * Outcome of a bulk CSV import.
 *
 * @param inserted number of rows successfully written to the database
 * @param errors   per-row failures, in encounter order; line numbers are
 *                 1-based and refer to the original CSV file (including
 *                 the header line)
 */
public record CsvImportResult(int inserted, List<RowError> errors) {

    public record RowError(int line, String reason, String rawLine) {}

    public boolean hasErrors() {
        return !errors.isEmpty();
    }
}

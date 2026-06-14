package com.expensetracker.dao;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Immutable filter criteria for searching expenses.
 *
 * Any field may be null, which means "don't filter on this column". The DAO
 * uses that to decide which {@code AND ...} fragments to add to the SQL and
 * which JDBC parameters to bind.
 *
 * A record fits this perfectly: just data + equals/hashCode/toString for free,
 * and the immutability keeps the criteria from being mutated while we're
 * halfway through building the SQL.
 *
 * Fields:
 *   from, to      — inclusive date range
 *   categoryId    — exact match on the FK
 *   minAmount,
 *   maxAmount     — inclusive amount range
 *   text          — case-insensitive substring match against the description
 */
public record ExpenseFilter(LocalDate from,
                            LocalDate to,
                            Integer categoryId,
                            BigDecimal minAmount,
                            BigDecimal maxAmount,
                            String text) {

    /** Convenience: empty filter = "match everything". */
    public static ExpenseFilter none() {
        return new ExpenseFilter(null, null, null, null, null, null);
    }

    public boolean isEmpty() {
        return from == null && to == null && categoryId == null
                && minAmount == null && maxAmount == null
                && (text == null || text.isBlank());
    }
}

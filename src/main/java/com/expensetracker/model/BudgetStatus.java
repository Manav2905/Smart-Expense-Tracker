package com.expensetracker.model;

import java.math.BigDecimal;

/**
 * Budget vs actual report row. Combines budgeted limit and spent amount
 * for a single category in a given month, with derived "remaining".
 *
 * categoryName may be "Overall" when describing the top-level budget.
 */
public class BudgetStatus {

    private final String categoryName;
    private final BigDecimal limit;
    private final BigDecimal spent;

    public BudgetStatus(String categoryName, BigDecimal limit, BigDecimal spent) {
        this.categoryName = categoryName;
        this.limit = limit;
        this.spent = spent == null ? BigDecimal.ZERO : spent;
    }

    public String getCategoryName() { return categoryName; }
    public BigDecimal getLimit()    { return limit; }
    public BigDecimal getSpent()    { return spent; }

    public BigDecimal getRemaining() {
        return limit == null ? null : limit.subtract(spent);
    }

    public boolean isOverBudget() {
        return limit != null && spent.compareTo(limit) > 0;
    }

    @Override
    public String toString() {
        String limitStr = limit == null ? "(no limit)" : limit.toPlainString();
        String remStr   = getRemaining() == null ? "-" : getRemaining().toPlainString();
        String flag     = isOverBudget() ? "  OVER!" : "";
        return String.format("%-14s  limit=%-10s  spent=%-10s  remaining=%-10s%s",
                categoryName, limitStr, spent.toPlainString(), remStr, flag);
    }
}

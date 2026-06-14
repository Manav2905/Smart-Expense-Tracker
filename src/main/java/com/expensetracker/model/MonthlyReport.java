package com.expensetracker.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * Aggregate result of "give me everything I need to render the monthly report".
 * Immutable so it can be safely passed across threads / cached.
 */
public final class MonthlyReport {

    private final int month;
    private final int year;
    private final BigDecimal total;
    private final List<CategorySpend> byCategory;
    private final List<BudgetStatus> budgetStatus;

    public MonthlyReport(int month, int year,
                         BigDecimal total,
                         List<CategorySpend> byCategory,
                         List<BudgetStatus> budgetStatus) {
        this.month = month;
        this.year = year;
        this.total = total;
        this.byCategory = List.copyOf(byCategory);     // defensive copy + immutable
        this.budgetStatus = List.copyOf(budgetStatus);
    }

    public int getMonth() { return month; }
    public int getYear() { return year; }
    public BigDecimal getTotal() { return total; }
    public List<CategorySpend> getByCategory() { return byCategory; }
    public List<BudgetStatus> getBudgetStatus() { return budgetStatus; }
}

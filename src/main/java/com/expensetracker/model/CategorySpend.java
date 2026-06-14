package com.expensetracker.model;

import java.math.BigDecimal;

/**
 * "How much did this user spend in category X during a period?"
 * Produced by aggregate queries (SUM ... GROUP BY category).
 */
public class CategorySpend {

    private final String categoryName;
    private final BigDecimal total;

    public CategorySpend(String categoryName, BigDecimal total) {
        this.categoryName = categoryName;
        this.total = total;
    }

    public String getCategoryName() { return categoryName; }
    public BigDecimal getTotal()    { return total; }

    @Override
    public String toString() {
        return String.format("%-14s %10s", categoryName, total);
    }
}

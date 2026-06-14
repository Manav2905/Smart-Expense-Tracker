package com.expensetracker.model;

import java.math.BigDecimal;

/**
 * Monthly spending limit set by a user, either overall (categoryId == null)
 * or for a specific category.
 * Maps to the dbo.Budgets table.
 */
public class Budget {

    private Integer budgetId;
    private Integer userId;
    private Integer categoryId;       // null means "overall monthly budget"
    private String categoryName;      // populated via JOIN for display
    private BigDecimal monthlyLimit;
    private int month;                // 1..12
    private int year;

    public Budget() {
    }

    public Budget(Integer userId, Integer categoryId, BigDecimal monthlyLimit,
                  int month, int year) {
        this.userId = userId;
        this.categoryId = categoryId;
        this.monthlyLimit = monthlyLimit;
        this.month = month;
        this.year = year;
    }

    public Integer getBudgetId() {
        return budgetId;
    }

    public void setBudgetId(Integer budgetId) {
        this.budgetId = budgetId;
    }

    public Integer getUserId() {
        return userId;
    }

    public void setUserId(Integer userId) {
        this.userId = userId;
    }

    public Integer getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Integer categoryId) {
        this.categoryId = categoryId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    public BigDecimal getMonthlyLimit() {
        return monthlyLimit;
    }

    public void setMonthlyLimit(BigDecimal monthlyLimit) {
        this.monthlyLimit = monthlyLimit;
    }

    public int getMonth() {
        return month;
    }

    public void setMonth(int month) {
        this.month = month;
    }

    public int getYear() {
        return year;
    }

    public void setYear(int year) {
        this.year = year;
    }

    @Override
    public String toString() {
        String cat;
        if (categoryName != null)      cat = categoryName;
        else if (categoryId == null)   cat = "Overall";
        else                           cat = "category-id=" + categoryId;

        return String.format("Budget{%s | %02d/%d | limit=%s}",
                cat, month, year, monthlyLimit);
    }
}

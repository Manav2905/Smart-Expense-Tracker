package com.expensetracker.dao;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.CategorySpend;

import java.math.BigDecimal;
import java.util.List;

public interface AnalyticsDAO {

    /** Total spent by a user during a specific month/year. */
    BigDecimal monthlyTotal(int userId, int month, int year) throws DatabaseException;

    /** Spend broken down by category for a given month, biggest first. */
    List<CategorySpend> categoryTotalsForMonth(int userId, int month, int year)
            throws DatabaseException;
}

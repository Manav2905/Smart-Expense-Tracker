package com.expensetracker.dao.impl;

import com.expensetracker.dao.AnalyticsDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.CategorySpend;
import com.expensetracker.util.DBConnection;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class AnalyticsDAOImpl implements AnalyticsDAO {

    private static final String MONTHLY_TOTAL =
            "SELECT COALESCE(SUM(amount), 0) AS total " +
            "FROM dbo.Expenses " +
            "WHERE user_id = ? AND MONTH(expense_date) = ? AND YEAR(expense_date) = ?";

    private static final String CATEGORY_TOTALS =
            "SELECT c.name AS category_name, SUM(e.amount) AS total " +
            "FROM dbo.Expenses e " +
            "JOIN dbo.Categories c ON c.category_id = e.category_id " +
            "WHERE e.user_id = ? AND MONTH(e.expense_date) = ? AND YEAR(e.expense_date) = ? " +
            "GROUP BY c.name " +
            "ORDER BY total DESC";

    @Override
    public BigDecimal monthlyTotal(int userId, int month, int year)
            throws DatabaseException {

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(MONTHLY_TOTAL)) {

            ps.setInt(1, userId);
            ps.setInt(2, month);
            ps.setInt(3, year);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    BigDecimal v = rs.getBigDecimal("total");
                    return v == null ? BigDecimal.ZERO : v;
                }
                return BigDecimal.ZERO;
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed to compute monthly total", e);
        }
    }

    @Override
    public List<CategorySpend> categoryTotalsForMonth(int userId, int month, int year)
            throws DatabaseException {

        List<CategorySpend> out = new ArrayList<>();

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(CATEGORY_TOTALS)) {

            ps.setInt(1, userId);
            ps.setInt(2, month);
            ps.setInt(3, year);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new CategorySpend(
                            rs.getString("category_name"),
                            rs.getBigDecimal("total")));
                }
            }
            return out;

        } catch (SQLException e) {
            throw new DatabaseException("Failed to compute category totals", e);
        }
    }
}

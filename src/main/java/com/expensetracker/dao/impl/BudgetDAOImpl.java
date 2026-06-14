package com.expensetracker.dao.impl;

import com.expensetracker.dao.BudgetDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Budget;
import com.expensetracker.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class BudgetDAOImpl implements BudgetDAO {

    private static final String INSERT =
            "INSERT INTO dbo.Budgets (user_id, category_id, monthly_limit, month, year) " +
            "VALUES (?, ?, ?, ?, ?)";

    private static final String DELETE_EXISTING_OVERALL =
            "DELETE FROM dbo.Budgets " +
            "WHERE user_id = ? AND category_id IS NULL AND month = ? AND year = ?";

    private static final String DELETE_EXISTING_CATEGORY =
            "DELETE FROM dbo.Budgets " +
            "WHERE user_id = ? AND category_id = ? AND month = ? AND year = ?";

    private static final String SELECT_OVERALL =
            "SELECT budget_id, user_id, category_id, monthly_limit, month, year " +
            "FROM dbo.Budgets " +
            "WHERE user_id = ? AND category_id IS NULL AND month = ? AND year = ?";

    private static final String SELECT_BY_MONTH =
            "SELECT b.budget_id, b.user_id, b.category_id, c.name AS category_name, " +
            "       b.monthly_limit, b.month, b.year " +
            "FROM dbo.Budgets b " +
            "LEFT JOIN dbo.Categories c ON c.category_id = b.category_id " +
            "WHERE b.user_id = ? AND b.month = ? AND b.year = ? " +
            "ORDER BY (CASE WHEN b.category_id IS NULL THEN 0 ELSE 1 END), c.name";

    @Override
    public void insert(Budget budget) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection()) {
            insert(conn, budget);
        } catch (SQLException e) {
            throw new DatabaseException("Failed to insert budget", e);
        }
    }

    @Override
    public void insert(Connection conn, Budget budget) throws DatabaseException {
        try (PreparedStatement ps = conn.prepareStatement(
                INSERT, Statement.RETURN_GENERATED_KEYS)) {

            ps.setInt(1, budget.getUserId());
            if (budget.getCategoryId() == null) {
                ps.setNull(2, Types.INTEGER);
            } else {
                ps.setInt(2, budget.getCategoryId());
            }
            ps.setBigDecimal(3, budget.getMonthlyLimit());
            ps.setInt(4, budget.getMonth());
            ps.setInt(5, budget.getYear());

            if (ps.executeUpdate() == 0) {
                throw new DatabaseException("Insert returned 0 rows for budget");
            }

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) budget.setBudgetId(keys.getInt(1));
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed to insert budget", e);
        }
    }

    @Override
    public int deleteIfExists(Connection conn, int userId, Integer categoryId,
                              int month, int year) throws DatabaseException {

        String sql = (categoryId == null) ? DELETE_EXISTING_OVERALL : DELETE_EXISTING_CATEGORY;

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            if (categoryId == null) {
                ps.setInt(2, month);
                ps.setInt(3, year);
            } else {
                ps.setInt(2, categoryId);
                ps.setInt(3, month);
                ps.setInt(4, year);
            }
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException("Failed to delete existing budget", e);
        }
    }

    @Override
    public Optional<Budget> findOverall(int userId, int month, int year)
            throws DatabaseException {

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_OVERALL)) {

            ps.setInt(1, userId);
            ps.setInt(2, month);
            ps.setInt(3, year);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapBasicRow(rs)) : Optional.empty();
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed to load overall budget", e);
        }
    }

    @Override
    public List<Budget> findByMonth(int userId, int month, int year)
            throws DatabaseException {

        List<Budget> out = new ArrayList<>();

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_MONTH)) {

            ps.setInt(1, userId);
            ps.setInt(2, month);
            ps.setInt(3, year);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Budget b = mapBasicRow(rs);
                    b.setCategoryName(rs.getString("category_name"));
                    out.add(b);
                }
            }
            return out;

        } catch (SQLException e) {
            throw new DatabaseException("Failed to load budgets for month", e);
        }
    }

    private Budget mapBasicRow(ResultSet rs) throws SQLException {
        Budget b = new Budget();
        b.setBudgetId(rs.getInt("budget_id"));
        b.setUserId(rs.getInt("user_id"));

        int catId = rs.getInt("category_id");
        b.setCategoryId(rs.wasNull() ? null : catId);

        b.setMonthlyLimit(rs.getBigDecimal("monthly_limit"));
        b.setMonth(rs.getInt("month"));
        b.setYear(rs.getInt("year"));
        return b;
    }
}

package com.expensetracker.dao.impl;

import com.expensetracker.dao.RecurringExpenseDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.RecurringExpense;
import com.expensetracker.model.RecurringExpense.Cadence;
import com.expensetracker.util.DBConnection;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class RecurringExpenseDAOImpl implements RecurringExpenseDAO {

    private static final String INSERT =
            "INSERT INTO dbo.RecurringExpenses " +
            "(user_id, category_id, amount, description, cadence, next_due, active) " +
            "VALUES (?, ?, ?, ?, ?, ?, 1)";

    private static final String UPDATE =
            "UPDATE dbo.RecurringExpenses " +
            "SET next_due = ?, last_run = ?, active = ? " +
            "WHERE recurring_id = ? AND user_id = ?";

    private static final String DELETE =
            "DELETE FROM dbo.RecurringExpenses WHERE recurring_id = ? AND user_id = ?";

    private static final String SELECT_BASE =
            "SELECT r.recurring_id, r.user_id, r.category_id, c.name AS category_name, " +
            "       r.amount, r.description, r.cadence, r.next_due, r.last_run, " +
            "       r.active, r.created_at " +
            "FROM dbo.RecurringExpenses r " +
            "JOIN dbo.Categories c ON c.category_id = r.category_id ";

    private static final String SELECT_BY_USER =
            SELECT_BASE + "WHERE r.user_id = ? ORDER BY r.active DESC, r.next_due ASC";

    private static final String SELECT_DUE =
            SELECT_BASE + "WHERE r.active = 1 AND r.next_due <= ? ORDER BY r.next_due ASC";

    @Override
    public void insert(RecurringExpense r) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     INSERT, Statement.RETURN_GENERATED_KEYS)) {

            ps.setInt(1, r.getUserId());
            ps.setInt(2, r.getCategoryId());
            ps.setBigDecimal(3, r.getAmount());
            ps.setString(4, r.getDescription());
            ps.setString(5, r.getCadence().name());
            ps.setDate(6, Date.valueOf(r.getNextDue()));

            if (ps.executeUpdate() == 0) {
                throw new DatabaseException("Insert returned 0 rows for recurring rule");
            }
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) r.setRecurringId(keys.getInt(1));
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to insert recurring rule", e);
        }
    }

    @Override
    public boolean update(Connection conn, RecurringExpense r) throws DatabaseException {
        try (PreparedStatement ps = conn.prepareStatement(UPDATE)) {
            ps.setDate(1, Date.valueOf(r.getNextDue()));
            ps.setDate(2, r.getLastRun() == null ? null : Date.valueOf(r.getLastRun()));
            ps.setBoolean(3, r.isActive());
            ps.setInt(4, r.getRecurringId());
            ps.setInt(5, r.getUserId());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException(
                    "Failed to update recurring rule id=" + r.getRecurringId(), e);
        }
    }

    @Override
    public boolean delete(int recurringId, int userId) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE)) {
            ps.setInt(1, recurringId);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Failed to delete recurring rule id=" + recurringId, e);
        }
    }

    @Override
    public List<RecurringExpense> findByUser(int userId) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_USER)) {
            ps.setInt(1, userId);
            return readList(ps);
        } catch (SQLException e) {
            throw new DatabaseException("Failed to list recurring rules for user " + userId, e);
        }
    }

    @Override
    public List<RecurringExpense> findDue(LocalDate today) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_DUE)) {
            ps.setDate(1, Date.valueOf(today));
            return readList(ps);
        } catch (SQLException e) {
            throw new DatabaseException("Failed to find due recurring rules", e);
        }
    }

    private List<RecurringExpense> readList(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            List<RecurringExpense> out = new ArrayList<>();
            while (rs.next()) out.add(mapRow(rs));
            return out;
        }
    }

    private RecurringExpense mapRow(ResultSet rs) throws SQLException {
        RecurringExpense r = new RecurringExpense();
        r.setRecurringId(rs.getInt("recurring_id"));
        r.setUserId(rs.getInt("user_id"));
        r.setCategoryId(rs.getInt("category_id"));
        r.setCategoryName(rs.getString("category_name"));
        r.setAmount(rs.getBigDecimal("amount"));
        r.setDescription(rs.getString("description"));
        r.setCadence(Cadence.valueOf(rs.getString("cadence")));
        r.setNextDue(rs.getDate("next_due").toLocalDate());
        Date last = rs.getDate("last_run");
        r.setLastRun(last == null ? null : last.toLocalDate());
        r.setActive(rs.getBoolean("active"));
        Timestamp ts = rs.getTimestamp("created_at");
        if (ts != null) r.setCreatedAt(ts.toLocalDateTime());
        return r;
    }
}

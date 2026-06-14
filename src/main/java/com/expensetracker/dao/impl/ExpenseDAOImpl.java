package com.expensetracker.dao.impl;

import com.expensetracker.dao.ExpenseDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Expense;
import com.expensetracker.util.DBConnection;
import com.expensetracker.dao.ExpenseFilter;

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
import java.util.Locale;
import java.util.Optional;

public class ExpenseDAOImpl implements ExpenseDAO {

    private static final String INSERT =
            "INSERT INTO dbo.Expenses (user_id, category_id, amount, description, expense_date) " +
            "VALUES (?, ?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE dbo.Expenses SET category_id = ?, amount = ?, description = ?, expense_date = ? " +
            "WHERE expense_id = ? AND user_id = ?";

    private static final String DELETE =
            "DELETE FROM dbo.Expenses WHERE expense_id = ? AND user_id = ?";

    // All read queries JOIN Categories so we can show the category name without
    // a second round-trip per row.
    private static final String SELECT_BASE =
            "SELECT e.expense_id, e.user_id, e.category_id, c.name AS category_name, " +
            "       e.amount, e.description, e.expense_date, e.created_at " +
            "FROM dbo.Expenses e " +
            "JOIN dbo.Categories c ON c.category_id = e.category_id ";

    private static final String SELECT_BY_ID =
            SELECT_BASE + "WHERE e.expense_id = ? AND e.user_id = ?";

    private static final String SELECT_BY_USER =
            SELECT_BASE + "WHERE e.user_id = ? ORDER BY e.expense_date DESC, e.expense_id DESC";

    private static final String SELECT_BY_USER_BETWEEN =
            SELECT_BASE +
            "WHERE e.user_id = ? AND e.expense_date BETWEEN ? AND ? " +
            "ORDER BY e.expense_date DESC, e.expense_id DESC";

    @Override
    public void insert(Expense expense) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection()) {
            insert(conn, expense);
        } catch (SQLException e) {
            throw new DatabaseException("Failed to insert expense", e);
        }
    }

    @Override
    public void insert(Connection conn, Expense expense) throws DatabaseException {
        try (PreparedStatement ps = conn.prepareStatement(
                INSERT, Statement.RETURN_GENERATED_KEYS)) {

            ps.setInt(1, expense.getUserId());
            ps.setInt(2, expense.getCategoryId());
            ps.setBigDecimal(3, expense.getAmount());
            ps.setString(4, expense.getDescription());
            ps.setDate(5, Date.valueOf(expense.getExpenseDate()));

            if (ps.executeUpdate() == 0) {
                throw new DatabaseException("Insert returned 0 rows for expense");
            }

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    expense.setExpenseId(keys.getInt(1));
                }
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed to insert expense", e);
        }
    }

    @Override
    public boolean update(Expense expense) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE)) {

            ps.setInt(1, expense.getCategoryId());
            ps.setBigDecimal(2, expense.getAmount());
            ps.setString(3, expense.getDescription());
            ps.setDate(4, Date.valueOf(expense.getExpenseDate()));
            ps.setInt(5, expense.getExpenseId());
            ps.setInt(6, expense.getUserId());

            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            throw new DatabaseException("Failed to update expense id=" + expense.getExpenseId(), e);
        }
    }

    @Override
    public boolean delete(int expenseId, int userId) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE)) {

            ps.setInt(1, expenseId);
            ps.setInt(2, userId);

            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            throw new DatabaseException("Failed to delete expense id=" + expenseId, e);
        }
    }

    @Override
    public Optional<Expense> findById(int expenseId, int userId) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID)) {

            ps.setInt(1, expenseId);
            ps.setInt(2, userId);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed to find expense id=" + expenseId, e);
        }
    }

    @Override
    public List<Expense> findByUser(int userId) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_USER)) {

            ps.setInt(1, userId);
            return readList(ps);

        } catch (SQLException e) {
            throw new DatabaseException("Failed to load expenses for user " + userId, e);
        }
    }

    @Override
    public List<Expense> findByUserBetween(int userId, LocalDate from, LocalDate to)
            throws DatabaseException {

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_USER_BETWEEN)) {

            ps.setInt(1, userId);
            ps.setDate(2, Date.valueOf(from));
            ps.setDate(3, Date.valueOf(to));
            return readList(ps);

        } catch (SQLException e) {
            throw new DatabaseException("Failed to load expenses for user " + userId, e);
        }
    }

    private List<Expense> readList(PreparedStatement ps) throws SQLException {
        List<Expense> out = new ArrayList<>();
        try (ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(mapRow(rs));
            }
        }
        return out;
    }

    /**
     * Dynamic search.
     *
     * Why we build the SQL with a StringBuilder and a parallel parameter list:
     *   - The shape of the WHERE clause depends on which filter fields are
     *     non-null; concatenating fragments is the simplest way to do that.
     *   - The VALUES still go through {@code PreparedStatement.setXxx(...)}
     *     in the same order we add them to the params list. The driver
     *     parameterises them properly, so there is zero risk of SQL injection
     *     even if the user types {@code '; DROP TABLE Expenses; --} into the
     *     text box.
     *
     * The user_id predicate is always present and uses the session userId, so
     * one user cannot read another user's rows even by tampering with the
     * query string.
     */
    @Override
    public List<Expense> search(int userId, ExpenseFilter filter) throws DatabaseException {
        if (filter == null) filter = ExpenseFilter.none();

        StringBuilder sql = new StringBuilder(SELECT_BASE).append("WHERE e.user_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(userId);

        if (filter.from() != null) {
            sql.append(" AND e.expense_date >= ?");
            params.add(Date.valueOf(filter.from()));
        }
        if (filter.to() != null) {
            sql.append(" AND e.expense_date <= ?");
            params.add(Date.valueOf(filter.to()));
        }
        if (filter.categoryId() != null) {
            sql.append(" AND e.category_id = ?");
            params.add(filter.categoryId());
        }
        if (filter.minAmount() != null) {
            sql.append(" AND e.amount >= ?");
            params.add(filter.minAmount());
        }
        if (filter.maxAmount() != null) {
            sql.append(" AND e.amount <= ?");
            params.add(filter.maxAmount());
        }
        if (filter.text() != null && !filter.text().isBlank()) {
            // LOWER + LIKE so the match is case-insensitive on any collation.
            // The wildcards are added on OUR side; the user-supplied string
            // becomes a single parameter and is never spliced into the SQL.
            sql.append(" AND LOWER(e.description) LIKE ?");
            params.add("%" + filter.text().toLowerCase(Locale.ROOT) + "%");
        }
        sql.append(" ORDER BY e.expense_date DESC, e.expense_id DESC");

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {

            for (int i = 0; i < params.size(); i++) {
                Object p = params.get(i);
                // setObject handles Integer / String / java.sql.Date / BigDecimal
                // by delegating to the right setter via JDBC type inference.
                ps.setObject(i + 1, p);
            }
            return readList(ps);

        } catch (SQLException e) {
            throw new DatabaseException("Failed to search expenses for user " + userId, e);
        }
    }

    private Expense mapRow(ResultSet rs) throws SQLException {
        Expense e = new Expense();
        e.setExpenseId(rs.getInt("expense_id"));
        e.setUserId(rs.getInt("user_id"));
        e.setCategoryId(rs.getInt("category_id"));
        e.setCategoryName(rs.getString("category_name"));
        e.setAmount(rs.getBigDecimal("amount"));
        e.setDescription(rs.getString("description"));

        Date d = rs.getDate("expense_date");
        if (d != null) e.setExpenseDate(d.toLocalDate());

        Timestamp ts = rs.getTimestamp("created_at");
        if (ts != null) e.setCreatedAt(ts.toLocalDateTime());

        return e;
    }
}

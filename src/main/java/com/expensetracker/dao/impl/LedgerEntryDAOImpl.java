package com.expensetracker.dao.impl;

import com.expensetracker.dao.LedgerEntryDAO;
import com.expensetracker.dao.LedgerFilter;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.LedgerEntry;
import com.expensetracker.model.LedgerEntry.Direction;
import com.expensetracker.model.LedgerEntry.Status;
import com.expensetracker.util.DBConnection;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * JDBC implementation for the People Ledger. Uses parameterised statements
 * everywhere; no string concatenation of user input into SQL.
 */
public class LedgerEntryDAOImpl implements LedgerEntryDAO {

    private static final String INSERT =
            "INSERT INTO dbo.PeopleLedger " +
            "(user_id, person_name, amount, direction, txn_date, due_date, note, status) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String UPDATE =
            "UPDATE dbo.PeopleLedger " +
            "SET person_name = ?, amount = ?, direction = ?, txn_date = ?, due_date = ?, note = ? " +
            "WHERE ledger_id = ? AND user_id = ?";

    private static final String DELETE =
            "DELETE FROM dbo.PeopleLedger WHERE ledger_id = ? AND user_id = ?";

    private static final String UPDATE_STATUS =
            "UPDATE dbo.PeopleLedger " +
            "SET status = ?, settled_at = ? " +
            "WHERE ledger_id = ? AND user_id = ?";

    private static final String SELECT_BASE =
            "SELECT ledger_id, user_id, person_name, amount, direction, txn_date, due_date, " +
            "       note, status, created_at, settled_at " +
            "FROM dbo.PeopleLedger ";

    private static final String SELECT_BY_ID =
            SELECT_BASE + "WHERE ledger_id = ? AND user_id = ?";

    private static final String PENDING_TOTALS =
            "SELECT direction, COALESCE(SUM(amount), 0) AS total " +
            "FROM dbo.PeopleLedger " +
            "WHERE user_id = ? AND status = 'PENDING' " +
            "GROUP BY direction";

    @Override
    public void insert(LedgerEntry e) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     INSERT, Statement.RETURN_GENERATED_KEYS)) {

            ps.setInt(1, e.getUserId());
            ps.setString(2, e.getPersonName());
            ps.setBigDecimal(3, e.getAmount());
            ps.setString(4, e.getDirection().name());
            ps.setDate(5, Date.valueOf(e.getTxnDate()));
            if (e.getDueDate() == null) ps.setNull(6, java.sql.Types.DATE);
            else                        ps.setDate(6, Date.valueOf(e.getDueDate()));
            if (e.getNote() == null) ps.setNull(7, java.sql.Types.VARCHAR);
            else                     ps.setString(7, e.getNote());
            ps.setString(8, e.getStatus() == null
                    ? Status.PENDING.name() : e.getStatus().name());

            if (ps.executeUpdate() == 0) {
                throw new DatabaseException("Insert returned 0 rows for ledger entry");
            }
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) e.setLedgerId(keys.getInt(1));
            }
        } catch (SQLException sqle) {
            throw new DatabaseException("Failed to insert ledger entry", sqle);
        }
    }

    @Override
    public boolean update(LedgerEntry e) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE)) {

            ps.setString(1, e.getPersonName());
            ps.setBigDecimal(2, e.getAmount());
            ps.setString(3, e.getDirection().name());
            ps.setDate(4, Date.valueOf(e.getTxnDate()));
            if (e.getDueDate() == null) ps.setNull(5, java.sql.Types.DATE);
            else                        ps.setDate(5, Date.valueOf(e.getDueDate()));
            if (e.getNote() == null) ps.setNull(6, java.sql.Types.VARCHAR);
            else                     ps.setString(6, e.getNote());
            ps.setInt(7, e.getLedgerId());
            ps.setInt(8, e.getUserId());
            return ps.executeUpdate() > 0;
        } catch (SQLException sqle) {
            throw new DatabaseException(
                    "Failed to update ledger entry id=" + e.getLedgerId(), sqle);
        }
    }

    @Override
    public boolean delete(int ledgerId, int userId) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE)) {
            ps.setInt(1, ledgerId);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Failed to delete ledger entry id=" + ledgerId, e);
        }
    }

    @Override
    public boolean updateStatus(int ledgerId, int userId, Status status)
            throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_STATUS)) {
            ps.setString(1, status.name());
            if (status == Status.SETTLED) {
                ps.setTimestamp(2, Timestamp.valueOf(java.time.LocalDateTime.now()));
            } else {
                ps.setNull(2, java.sql.Types.TIMESTAMP);
            }
            ps.setInt(3, ledgerId);
            ps.setInt(4, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException(
                    "Failed to update status for ledger entry id=" + ledgerId, e);
        }
    }

    @Override
    public Optional<LedgerEntry> findById(int ledgerId, int userId)
            throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID)) {
            ps.setInt(1, ledgerId);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to load ledger entry id=" + ledgerId, e);
        }
    }

    @Override
    public List<LedgerEntry> findByUser(int userId, LedgerFilter f)
            throws DatabaseException {

        // Build the WHERE clause dynamically. user_id is always pinned.
        StringBuilder sql = new StringBuilder(SELECT_BASE).append("WHERE user_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(userId);

        if (f != null) {
            if (f.getDirection() != null) {
                sql.append(" AND direction = ?");
                params.add(f.getDirection().name());
            }
            if (f.getStatus() != null) {
                sql.append(" AND status = ?");
                params.add(f.getStatus().name());
            }
            if (f.getPerson() != null) {
                sql.append(" AND LOWER(person_name) LIKE ?");
                params.add("%" + f.getPerson().toLowerCase() + "%");
            }
            if (f.getHappenedSince() != null) {
                sql.append(" AND txn_date >= ?");
                params.add(Date.valueOf(f.getHappenedSince()));
            }
            if (f.getDueBy() != null) {
                sql.append(" AND due_date IS NOT NULL AND due_date <= ?");
                params.add(Date.valueOf(f.getDueBy()));
            }
            if (f.getSearch() != null) {
                sql.append(" AND (LOWER(person_name) LIKE ? OR LOWER(COALESCE(note,'')) LIKE ?)");
                String like = "%" + f.getSearch().toLowerCase() + "%";
                params.add(like);
                params.add(like);
            }
        }

        sql.append(" ORDER BY ")
           .append("CASE WHEN status = 'PENDING' THEN 0 ELSE 1 END, ")
           .append("txn_date DESC, ledger_id DESC");

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {

            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                List<LedgerEntry> out = new ArrayList<>();
                while (rs.next()) out.add(mapRow(rs));
                return out;
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to list ledger entries for user " + userId, e);
        }
    }

    @Override
    public Map<Direction, BigDecimal> pendingTotalsByDirection(int userId)
            throws DatabaseException {

        Map<Direction, BigDecimal> totals = new EnumMap<>(Direction.class);
        totals.put(Direction.GIVE, BigDecimal.ZERO);
        totals.put(Direction.TAKE, BigDecimal.ZERO);

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(PENDING_TOTALS)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Direction d = Direction.valueOf(rs.getString("direction"));
                    totals.put(d, rs.getBigDecimal("total"));
                }
            }
            return totals;
        } catch (SQLException e) {
            throw new DatabaseException(
                    "Failed to compute ledger totals for user " + userId, e);
        }
    }

    // ----------------------------------------------------------- row mapper

    private LedgerEntry mapRow(ResultSet rs) throws SQLException {
        LedgerEntry e = new LedgerEntry();
        e.setLedgerId(rs.getInt("ledger_id"));
        e.setUserId(rs.getInt("user_id"));
        e.setPersonName(rs.getString("person_name"));
        e.setAmount(rs.getBigDecimal("amount"));
        e.setDirection(Direction.valueOf(rs.getString("direction")));
        e.setTxnDate(rs.getDate("txn_date").toLocalDate());
        Date due = rs.getDate("due_date");
        if (due != null) e.setDueDate(due.toLocalDate());
        e.setNote(rs.getString("note"));
        e.setStatus(Status.valueOf(rs.getString("status")));
        Timestamp created = rs.getTimestamp("created_at");
        if (created != null) e.setCreatedAt(created.toLocalDateTime());
        Timestamp settled = rs.getTimestamp("settled_at");
        if (settled != null) e.setSettledAt(settled.toLocalDateTime());
        return e;
    }
}

package com.expensetracker.dao.impl;

import com.expensetracker.dao.LoanDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Loan;
import com.expensetracker.model.Loan.Status;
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
import java.util.List;
import java.util.Optional;

/**
 * JDBC implementation for {@link LoanDAO}. Every statement is parameterised;
 * user_id is always pinned so a user can never see or touch another user's row.
 */
public class LoanDAOImpl implements LoanDAO {

    private static final String INSERT =
            "INSERT INTO dbo.Loans " +
            "(user_id, loan_type, bank_name, principal_amount, interest_rate, " +
            " tenure_months, start_date, emi_amount, emis_paid, last_paid_month, " +
            " status, note) " +
            "VALUES (?,?,?,?,?,?,?,?,?,?,?,?)";

    private static final String UPDATE =
            "UPDATE dbo.Loans SET " +
            " loan_type = ?, bank_name = ?, principal_amount = ?, interest_rate = ?, " +
            " tenure_months = ?, start_date = ?, emi_amount = ?, status = ?, note = ? " +
            "WHERE loan_id = ? AND user_id = ?";

    private static final String DELETE =
            "DELETE FROM dbo.Loans WHERE loan_id = ? AND user_id = ?";

    private static final String SELECT_BASE =
            "SELECT loan_id, user_id, loan_type, bank_name, principal_amount, " +
            "       interest_rate, tenure_months, start_date, emi_amount, emis_paid, " +
            "       last_paid_month, status, note, created_at " +
            "FROM dbo.Loans ";

    private static final String SELECT_BY_ID =
            SELECT_BASE + "WHERE loan_id = ? AND user_id = ?";

    private static final String SELECT_BY_USER =
            SELECT_BASE + "WHERE user_id = ? " +
            "ORDER BY CASE WHEN status = 'ACTIVE' THEN 0 ELSE 1 END, " +
            "         start_date DESC, loan_id DESC";

    private static final String MARK_PAID =
            "UPDATE dbo.Loans " +
            "SET emis_paid = emis_paid + 1, last_paid_month = ?, " +
            "    status = CASE WHEN emis_paid + 1 >= tenure_months THEN 'CLOSED' ELSE status END " +
            "WHERE loan_id = ? AND user_id = ? " +
            "  AND (last_paid_month IS NULL OR last_paid_month <> ?) " +
            "  AND emis_paid < tenure_months";

    private static final String SUM_OUTSTANDING =
            "SELECT COALESCE(SUM(emi_amount * (tenure_months - emis_paid)), 0) " +
            "FROM dbo.Loans WHERE user_id = ? AND status = 'ACTIVE'";

    private static final String SUM_MONTHLY_EMI =
            "SELECT COALESCE(SUM(emi_amount), 0) " +
            "FROM dbo.Loans WHERE user_id = ? AND status = 'ACTIVE' AND emis_paid < tenure_months";

    @Override
    public void insert(Loan l) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, l.getUserId());
            ps.setString(2, l.getLoanType());
            ps.setString(3, l.getBankName());
            ps.setBigDecimal(4, l.getPrincipalAmount());
            ps.setBigDecimal(5, l.getInterestRate());
            ps.setInt(6, l.getTenureMonths());
            ps.setDate(7, Date.valueOf(l.getStartDate()));
            ps.setBigDecimal(8, l.getEmiAmount());
            ps.setInt(9, l.getEmisPaid() == null ? 0 : l.getEmisPaid());
            if (l.getLastPaidMonth() == null) ps.setNull(10, java.sql.Types.CHAR);
            else                              ps.setString(10, l.getLastPaidMonth());
            ps.setString(11, l.getStatus() == null ? Status.ACTIVE.name() : l.getStatus().name());
            if (l.getNote() == null) ps.setNull(12, java.sql.Types.VARCHAR);
            else                     ps.setString(12, l.getNote());

            if (ps.executeUpdate() == 0) throw new DatabaseException("Insert 0 rows for loan");
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) l.setLoanId(keys.getInt(1));
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to insert loan", e);
        }
    }

    @Override
    public boolean update(Loan l) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(UPDATE)) {
            ps.setString(1, l.getLoanType());
            ps.setString(2, l.getBankName());
            ps.setBigDecimal(3, l.getPrincipalAmount());
            ps.setBigDecimal(4, l.getInterestRate());
            ps.setInt(5, l.getTenureMonths());
            ps.setDate(6, Date.valueOf(l.getStartDate()));
            ps.setBigDecimal(7, l.getEmiAmount());
            ps.setString(8, l.getStatus().name());
            if (l.getNote() == null) ps.setNull(9, java.sql.Types.VARCHAR);
            else                     ps.setString(9, l.getNote());
            ps.setInt(10, l.getLoanId());
            ps.setInt(11, l.getUserId());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Failed to update loan id=" + l.getLoanId(), e);
        }
    }

    @Override
    public boolean delete(int loanId, int userId) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(DELETE)) {
            ps.setInt(1, loanId);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Failed to delete loan id=" + loanId, e);
        }
    }

    @Override
    public Optional<Loan> findById(int loanId, int userId) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(SELECT_BY_ID)) {
            ps.setInt(1, loanId);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to load loan id=" + loanId, e);
        }
    }

    @Override
    public List<Loan> findByUser(int userId) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(SELECT_BY_USER)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Loan> out = new ArrayList<>();
                while (rs.next()) out.add(map(rs));
                return out;
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to list loans for user " + userId, e);
        }
    }

    @Override
    public boolean markPaidForMonth(int loanId, int userId, String yyyyMm)
            throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(MARK_PAID)) {
            ps.setString(1, yyyyMm);
            ps.setInt(2, loanId);
            ps.setInt(3, userId);
            ps.setString(4, yyyyMm);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Failed to mark paid for loan id=" + loanId, e);
        }
    }

    @Override
    public BigDecimal totalOutstanding(int userId) throws DatabaseException {
        return scalar(SUM_OUTSTANDING, userId);
    }

    @Override
    public BigDecimal totalMonthlyEmi(int userId) throws DatabaseException {
        return scalar(SUM_MONTHLY_EMI, userId);
    }

    private BigDecimal scalar(String sql, int userId) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getBigDecimal(1) != null
                        ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        } catch (SQLException e) {
            throw new DatabaseException("Loan aggregate failed for user " + userId, e);
        }
    }

    private Loan map(ResultSet rs) throws SQLException {
        Loan l = new Loan();
        l.setLoanId(rs.getInt("loan_id"));
        l.setUserId(rs.getInt("user_id"));
        l.setLoanType(rs.getString("loan_type"));
        l.setBankName(rs.getString("bank_name"));
        l.setPrincipalAmount(rs.getBigDecimal("principal_amount"));
        l.setInterestRate(rs.getBigDecimal("interest_rate"));
        l.setTenureMonths(rs.getInt("tenure_months"));
        l.setStartDate(rs.getDate("start_date").toLocalDate());
        l.setEmiAmount(rs.getBigDecimal("emi_amount"));
        l.setEmisPaid(rs.getInt("emis_paid"));
        l.setLastPaidMonth(rs.getString("last_paid_month"));
        l.setStatus(Status.valueOf(rs.getString("status")));
        l.setNote(rs.getString("note"));
        Timestamp ts = rs.getTimestamp("created_at");
        if (ts != null) l.setCreatedAt(ts.toLocalDateTime());
        return l;
    }
}

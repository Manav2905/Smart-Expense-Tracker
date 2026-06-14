package com.expensetracker.dao.impl;

import com.expensetracker.dao.InvestmentDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Investment;
import com.expensetracker.util.DBConnection;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class InvestmentDAOImpl implements InvestmentDAO {

    private static final String INSERT =
            "INSERT INTO dbo.Investments " +
            "(user_id, asset_name, ticker_symbol, investment_type, quantity, " +
            " purchase_price, purchase_date, manual_price, note) " +
            "VALUES (?,?,?,?,?,?,?,?,?)";

    private static final String UPDATE =
            "UPDATE dbo.Investments SET " +
            " asset_name = ?, ticker_symbol = ?, investment_type = ?, quantity = ?, " +
            " purchase_price = ?, purchase_date = ?, manual_price = ?, note = ? " +
            "WHERE investment_id = ? AND user_id = ?";

    private static final String DELETE =
            "DELETE FROM dbo.Investments WHERE investment_id = ? AND user_id = ?";

    private static final String SELECT_BASE =
            "SELECT investment_id, user_id, asset_name, ticker_symbol, investment_type, " +
            "       quantity, purchase_price, purchase_date, manual_price, note, created_at " +
            "FROM dbo.Investments ";

    private static final String SELECT_BY_ID =
            SELECT_BASE + "WHERE investment_id = ? AND user_id = ?";

    private static final String SELECT_BY_USER =
            SELECT_BASE + "WHERE user_id = ? ORDER BY purchase_date DESC, investment_id DESC";

    @Override
    public void insert(Investment i) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, i.getUserId());
            ps.setString(2, i.getAssetName());
            setNullableString(ps, 3, i.getTickerSymbol());
            ps.setString(4, i.getInvestmentType());
            ps.setBigDecimal(5, i.getQuantity());
            ps.setBigDecimal(6, i.getPurchasePrice());
            ps.setDate(7, Date.valueOf(i.getPurchaseDate()));
            if (i.getManualPrice() == null) ps.setNull(8, Types.DECIMAL);
            else                            ps.setBigDecimal(8, i.getManualPrice());
            setNullableString(ps, 9, i.getNote());

            if (ps.executeUpdate() == 0) throw new DatabaseException("Insert 0 rows for investment");
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) i.setInvestmentId(keys.getInt(1));
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to insert investment", e);
        }
    }

    @Override
    public boolean update(Investment i) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(UPDATE)) {
            ps.setString(1, i.getAssetName());
            setNullableString(ps, 2, i.getTickerSymbol());
            ps.setString(3, i.getInvestmentType());
            ps.setBigDecimal(4, i.getQuantity());
            ps.setBigDecimal(5, i.getPurchasePrice());
            ps.setDate(6, Date.valueOf(i.getPurchaseDate()));
            if (i.getManualPrice() == null) ps.setNull(7, Types.DECIMAL);
            else                            ps.setBigDecimal(7, i.getManualPrice());
            setNullableString(ps, 8, i.getNote());
            ps.setInt(9, i.getInvestmentId());
            ps.setInt(10, i.getUserId());
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Failed to update investment id=" + i.getInvestmentId(), e);
        }
    }

    @Override
    public boolean delete(int id, int userId) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(DELETE)) {
            ps.setInt(1, id);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DatabaseException("Failed to delete investment id=" + id, e);
        }
    }

    @Override
    public Optional<Investment> findById(int id, int userId) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(SELECT_BY_ID)) {
            ps.setInt(1, id);
            ps.setInt(2, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to load investment id=" + id, e);
        }
    }

    @Override
    public List<Investment> findByUser(int userId) throws DatabaseException {
        try (Connection c = DBConnection.getConnection();
             PreparedStatement ps = c.prepareStatement(SELECT_BY_USER)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Investment> out = new ArrayList<>();
                while (rs.next()) out.add(map(rs));
                return out;
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to list investments for user " + userId, e);
        }
    }

    private static void setNullableString(PreparedStatement ps, int idx, String v) throws SQLException {
        if (v == null || v.isBlank()) ps.setNull(idx, Types.VARCHAR);
        else                          ps.setString(idx, v.trim());
    }

    private Investment map(ResultSet rs) throws SQLException {
        Investment i = new Investment();
        i.setInvestmentId(rs.getInt("investment_id"));
        i.setUserId(rs.getInt("user_id"));
        i.setAssetName(rs.getString("asset_name"));
        i.setTickerSymbol(rs.getString("ticker_symbol"));
        i.setInvestmentType(rs.getString("investment_type"));
        i.setQuantity(rs.getBigDecimal("quantity"));
        i.setPurchasePrice(rs.getBigDecimal("purchase_price"));
        i.setPurchaseDate(rs.getDate("purchase_date").toLocalDate());
        i.setManualPrice(rs.getBigDecimal("manual_price"));
        i.setNote(rs.getString("note"));
        Timestamp ts = rs.getTimestamp("created_at");
        if (ts != null) i.setCreatedAt(ts.toLocalDateTime());
        return i;
    }
}

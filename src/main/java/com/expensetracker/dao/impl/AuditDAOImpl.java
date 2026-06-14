package com.expensetracker.dao.impl;

import com.expensetracker.dao.AuditDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.AuditEvent;
import com.expensetracker.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

public class AuditDAOImpl implements AuditDAO {

    private static final String INSERT =
            "INSERT INTO dbo.AuditLog (user_id, action, detail) VALUES (?, ?, ?)";

    // TOP n is the SQL Server equivalent of LIMIT.
    private static final String RECENT =
            "SELECT TOP (?) audit_id, user_id, action, detail, occurred_at " +
            "FROM dbo.AuditLog ORDER BY occurred_at DESC, audit_id DESC";

    @Override
    public void insert(AuditEvent ev) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT)) {

            if (ev.getUserId() == null) ps.setNull(1, Types.INTEGER);
            else                        ps.setInt(1, ev.getUserId());

            ps.setString(2, ev.getAction());
            ps.setString(3, ev.getDetail());
            ps.executeUpdate();

        } catch (SQLException e) {
            throw new DatabaseException("Failed to insert audit event", e);
        }
    }

    @Override
    public List<AuditEvent> findRecent(int limit) throws DatabaseException {
        List<AuditEvent> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(RECENT)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(mapRow(rs));
            }
            return out;
        } catch (SQLException e) {
            throw new DatabaseException("Failed to load audit log", e);
        }
    }

    private AuditEvent mapRow(ResultSet rs) throws SQLException {
        AuditEvent e = new AuditEvent();
        e.setAuditId(rs.getLong("audit_id"));
        int uid = rs.getInt("user_id");
        e.setUserId(rs.wasNull() ? null : uid);
        e.setAction(rs.getString("action"));
        e.setDetail(rs.getString("detail"));
        Timestamp ts = rs.getTimestamp("occurred_at");
        if (ts != null) e.setOccurredAt(ts.toLocalDateTime());
        return e;
    }
}

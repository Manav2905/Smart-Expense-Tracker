package com.expensetracker.dao.impl;

import com.expensetracker.dao.UserDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.User;
import com.expensetracker.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class UserDAOImpl implements UserDAO {

    private static final String INSERT_USER =
            "INSERT INTO dbo.Users (username, email, password_hash) VALUES (?, ?, ?)";

    private static final String SELECT_BY_USERNAME =
            "SELECT user_id, username, email, password_hash, created_at, is_admin " +
            "FROM dbo.Users WHERE username = ?";

    private static final String SELECT_BY_ID =
            "SELECT user_id, username, email, password_hash, created_at, is_admin " +
            "FROM dbo.Users WHERE user_id = ?";

    private static final String CHECK_EXISTS =
            "SELECT 1 FROM dbo.Users WHERE username = ? OR email = ?";

    private static final String SELECT_BY_EMAIL =
            "SELECT user_id, username, email, password_hash, created_at, is_admin " +
            "FROM dbo.Users WHERE email = ?";

    private static final String SELECT_ALL =
            "SELECT user_id, username, email, password_hash, created_at, is_admin " +
            "FROM dbo.Users ORDER BY user_id";

    private static final String UPDATE_PASSWORD =
            "UPDATE dbo.Users SET password_hash = ? WHERE user_id = ?";

    private static final String UPDATE_ADMIN =
            "UPDATE dbo.Users SET is_admin = ? WHERE user_id = ?";

    @Override
    public void insert(User user) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     INSERT_USER, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, user.getUsername());
            ps.setString(2, user.getEmail());
            ps.setString(3, user.getPasswordHash());

            int rows = ps.executeUpdate();
            if (rows == 0) {
                throw new DatabaseException("Insert returned 0 rows for user " + user.getUsername());
            }

            // Pull the auto-generated user_id back into the object.
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    user.setUserId(keys.getInt(1));
                }
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed to insert user " + user.getUsername(), e);
        }
    }

    @Override
    public Optional<User> findByUsername(String username) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_USERNAME)) {

            ps.setString(1, username);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed to find user by username " + username, e);
        }
    }

    @Override
    public Optional<User> findById(int userId) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID)) {

            ps.setInt(1, userId);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed to find user id=" + userId, e);
        }
    }

    @Override
    public boolean existsByUsernameOrEmail(String username, String email) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(CHECK_EXISTS)) {

            ps.setString(1, username);
            ps.setString(2, email);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed duplicate check for " + username, e);
        }
    }

    @Override
    public Optional<User> findByEmail(String email) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_EMAIL)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new DatabaseException("Failed to find user by email", e);
        }
    }

    @Override
    public List<User> listAll() throws DatabaseException {
        List<User> out = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_ALL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) out.add(mapRow(rs));
            return out;
        } catch (SQLException e) {
            throw new DatabaseException("Failed to list users", e);
        }
    }

    @Override
    public void updatePassword(int userId, String passwordHash) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_PASSWORD)) {
            ps.setString(1, passwordHash);
            ps.setInt(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException("Failed to update password for user " + userId, e);
        }
    }

    @Override
    public void setAdmin(int userId, boolean admin) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_ADMIN)) {
            ps.setBoolean(1, admin);
            ps.setInt(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DatabaseException("Failed to toggle admin for user " + userId, e);
        }
    }

    private User mapRow(ResultSet rs) throws SQLException {
        User u = new User();
        u.setUserId(rs.getInt("user_id"));
        u.setUsername(rs.getString("username"));
        u.setEmail(rs.getString("email"));
        u.setPasswordHash(rs.getString("password_hash"));
        u.setAdmin(rs.getBoolean("is_admin"));

        Timestamp ts = rs.getTimestamp("created_at");
        if (ts != null) {
            u.setCreatedAt(ts.toLocalDateTime());
        }
        return u;
    }
}

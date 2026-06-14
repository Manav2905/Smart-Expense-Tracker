package com.expensetracker.dao.impl;

import com.expensetracker.dao.CategoryDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Category;
import com.expensetracker.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class CategoryDAOImpl implements CategoryDAO {

    private static final String SELECT_ALL =
            "SELECT category_id, name, description FROM dbo.Categories ORDER BY name";

    private static final String SELECT_BY_ID =
            "SELECT category_id, name, description FROM dbo.Categories WHERE category_id = ?";

    private static final String SELECT_BY_NAME =
            "SELECT category_id, name, description FROM dbo.Categories WHERE name = ?";

    @Override
    public List<Category> findAll() throws DatabaseException {
        List<Category> list = new ArrayList<>();

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_ALL);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                list.add(mapRow(rs));
            }
            return list;

        } catch (SQLException e) {
            throw new DatabaseException("Failed to load categories", e);
        }
    }

    @Override
    public Optional<Category> findById(int categoryId) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID)) {

            ps.setInt(1, categoryId);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed to find category id=" + categoryId, e);
        }
    }

    @Override
    public Optional<Category> findByName(String name) throws DatabaseException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_NAME)) {

            ps.setString(1, name);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }

        } catch (SQLException e) {
            throw new DatabaseException("Failed to find category name=" + name, e);
        }
    }

    private Category mapRow(ResultSet rs) throws SQLException {
        Category c = new Category();
        c.setCategoryId(rs.getInt("category_id"));
        c.setName(rs.getString("name"));
        c.setDescription(rs.getString("description"));
        return c;
    }
}

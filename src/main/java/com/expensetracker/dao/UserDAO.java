package com.expensetracker.dao;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.User;

import java.util.List;
import java.util.Optional;

public interface UserDAO {

    /**
     * Inserts a new user. The generated user_id is set back on the user object.
     */
    void insert(User user) throws DatabaseException;

    Optional<User> findByUsername(String username) throws DatabaseException;

    Optional<User> findById(int userId) throws DatabaseException;

    Optional<User> findByEmail(String email) throws DatabaseException;

    boolean existsByUsernameOrEmail(String username, String email) throws DatabaseException;

    List<User> listAll() throws DatabaseException;

    void updatePassword(int userId, String passwordHash) throws DatabaseException;

    void setAdmin(int userId, boolean admin) throws DatabaseException;
}

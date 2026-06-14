package com.expensetracker.dao;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Expense;

import java.sql.Connection;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ExpenseDAO {

    /** Standalone insert - acquires its own connection. */
    void insert(Expense expense) throws DatabaseException;

    /** Insert participating in an outer transaction (uses caller's connection). */
    void insert(Connection conn, Expense expense) throws DatabaseException;

    boolean update(Expense expense) throws DatabaseException;

    boolean delete(int expenseId, int userId) throws DatabaseException;

    Optional<Expense> findById(int expenseId, int userId) throws DatabaseException;

    List<Expense> findByUser(int userId) throws DatabaseException;

    List<Expense> findByUserBetween(int userId, LocalDate from, LocalDate to)
            throws DatabaseException;

    /**
     * Flexible search. Any null field in {@link ExpenseFilter} means
     * "don't constrain on this column". Returns results sorted by date desc.
     */
    List<Expense> search(int userId, ExpenseFilter filter) throws DatabaseException;
}

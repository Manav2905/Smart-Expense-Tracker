package com.expensetracker.dao;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Budget;

import java.sql.Connection;
import java.util.List;
import java.util.Optional;

public interface BudgetDAO {

    /** Standalone insert (own connection). */
    void insert(Budget budget) throws DatabaseException;

    /** Insert participating in a caller-controlled transaction. */
    void insert(Connection conn, Budget budget) throws DatabaseException;

    /**
     * Deletes an existing budget for the same user / category / month / year,
     * if any. Used by the upsert flow. categoryId may be null (overall budget).
     */
    int deleteIfExists(Connection conn, int userId, Integer categoryId,
                       int month, int year) throws DatabaseException;

    Optional<Budget> findOverall(int userId, int month, int year) throws DatabaseException;

    List<Budget> findByMonth(int userId, int month, int year) throws DatabaseException;
}

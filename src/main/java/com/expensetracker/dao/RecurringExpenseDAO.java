package com.expensetracker.dao;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.RecurringExpense;

import java.sql.Connection;
import java.time.LocalDate;
import java.util.List;

public interface RecurringExpenseDAO {

    void insert(RecurringExpense rule) throws DatabaseException;

    /** Update next_due / last_run / active, scoped to (recurring_id, user_id). */
    boolean update(Connection conn, RecurringExpense rule) throws DatabaseException;

    boolean delete(int recurringId, int userId) throws DatabaseException;

    List<RecurringExpense> findByUser(int userId) throws DatabaseException;

    /**
     * All ACTIVE rules across all users whose next_due is on or before {@code today}.
     * Used by the scheduler. Sorted by next_due ascending so we process oldest
     * misses first.
     */
    List<RecurringExpense> findDue(LocalDate today) throws DatabaseException;
}

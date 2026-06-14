package com.expensetracker.service;

import com.expensetracker.dao.ExpenseDAO;
import com.expensetracker.dao.RecurringExpenseDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.Expense;
import com.expensetracker.model.RecurringExpense;
import com.expensetracker.model.RecurringExpense.Cadence;
import com.expensetracker.util.DBConnection;
import com.expensetracker.util.InputValidator;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

/**
 * Business logic for "expense rules" that the scheduler materialises
 * into real Expense rows on a cadence (daily / weekly / monthly).
 *
 * The actual scheduling is done by {@link RecurringScheduler}; this class
 * owns the rules themselves and the {@link #runDue(LocalDate)} method that
 * the scheduler calls each tick.
 *
 * Idempotency comes from the (insert expense, advance next_due) pair being
 * executed in a single JDBC transaction. If the JVM dies between the two,
 * the transaction rolls back and the rule will be picked up next tick.
 */
public class RecurringExpenseService {

    private final RecurringExpenseDAO recurringDAO;
    private final ExpenseDAO expenseDAO;
    private final NotificationService notifications;     // optional

    public RecurringExpenseService(RecurringExpenseDAO recurringDAO,
                                   ExpenseDAO expenseDAO,
                                   NotificationService notifications) {
        this.recurringDAO  = recurringDAO;
        this.expenseDAO    = expenseDAO;
        this.notifications = notifications;
    }

    public List<RecurringExpense> listForUser(int userId) throws DatabaseException {
        return recurringDAO.findByUser(userId);
    }

    public RecurringExpense create(int userId, int categoryId, BigDecimal amount,
                                   String description, Cadence cadence,
                                   LocalDate firstDue)
            throws InvalidInputException, DatabaseException {

        InputValidator.requirePositiveAmount(amount);
        if (cadence == null)  throw new InvalidInputException("Cadence is required");
        if (firstDue == null) throw new InvalidInputException("First due date is required");

        RecurringExpense r = new RecurringExpense();
        r.setUserId(userId);
        r.setCategoryId(categoryId);
        r.setAmount(amount);
        r.setDescription(description);
        r.setCadence(cadence);
        r.setNextDue(firstDue);
        r.setActive(true);
        recurringDAO.insert(r);
        return r;
    }

    public void delete(int recurringId, int userId)
            throws InvalidInputException, DatabaseException {
        if (!recurringDAO.delete(recurringId, userId)) {
            throw new InvalidInputException(
                    "No recurring rule with id " + recurringId + " for this user");
        }
    }

    /**
     * Materialise every due rule into an Expense row, then advance its
     * next_due / last_run. Returns the number of rules processed.
     *
     * The work for each rule runs in its own transaction so one bad rule
     * (e.g. a category that was deleted) can't poison the rest.
     *
     * Misses are caught up one cadence step per tick. That keeps the logic
     * simple; if a rule is overdue by a week and runs hourly, it will
     * "catch up" over the next hour. Good enough for a hobby app.
     */
    public int runDue(LocalDate today) throws DatabaseException {
        List<RecurringExpense> due = recurringDAO.findDue(today);
        int processed = 0;
        for (RecurringExpense r : due) {
            try {
                runOne(r, today);
                processed++;
            } catch (DatabaseException ex) {
                // Log and continue. A single broken rule must not halt the rest.
                System.err.println("[recurring] failed rule id=" + r.getRecurringId()
                        + " : " + ex.getMessage());
            }
        }
        return processed;
    }

    private void runOne(RecurringExpense rule, LocalDate today) throws DatabaseException {
        Connection conn = null;
        try {
            conn = DBConnection.getConnection();
            conn.setAutoCommit(false);

            Expense e = new Expense(
                    rule.getUserId(),
                    rule.getCategoryId(),
                    rule.getAmount(),
                    rule.getDescription(),
                    rule.getNextDue());      // dated as the day it was DUE, not today
            expenseDAO.insert(conn, e);

            rule.setLastRun(today);
            rule.setNextDue(rule.getCadence().advance(rule.getNextDue()));
            recurringDAO.update(conn, rule);

            conn.commit();
        } catch (SQLException sqle) {
            rollbackQuietly(conn);
            throw new DatabaseException(
                    "Recurring run failed for rule id=" + rule.getRecurringId(), sqle);
        } catch (DatabaseException dbe) {
            rollbackQuietly(conn);
            throw dbe;
        } finally {
            closeQuietly(conn);
        }

        // Fire-and-forget budget check, same pattern as ExpenseService.addExpense.
        if (notifications != null) {
            notifications.submit(new NotificationService.BudgetCheckEvent(
                    rule.getUserId(),
                    today.getMonthValue(),
                    today.getYear()));
        }
    }

    private static void rollbackQuietly(Connection c) {
        if (c == null) return;
        try { c.rollback(); } catch (SQLException ignored) {}
    }

    private static void closeQuietly(Connection c) {
        if (c == null) return;
        try { c.setAutoCommit(true); } catch (SQLException ignored) {}
        try { c.close(); }            catch (SQLException ignored) {}
    }
}

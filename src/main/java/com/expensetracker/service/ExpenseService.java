package com.expensetracker.service;

import com.expensetracker.dao.ExpenseDAO;
import com.expensetracker.dao.ExpenseFilter;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.Category;
import com.expensetracker.model.Expense;
import com.expensetracker.util.Csv;
import com.expensetracker.util.DBConnection;
import com.expensetracker.util.InputValidator;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class ExpenseService {

    private final ExpenseDAO expenseDAO;
    private final NotificationService notifications;   // optional; null = no async alerts
    private final CategoryService categoryService;     // optional; only needed for CSV import

    public ExpenseService(ExpenseDAO expenseDAO) {
        this(expenseDAO, null, null);
    }

    public ExpenseService(ExpenseDAO expenseDAO, NotificationService notifications) {
        this(expenseDAO, notifications, null);
    }

    public ExpenseService(ExpenseDAO expenseDAO,
                          NotificationService notifications,
                          CategoryService categoryService) {
        this.expenseDAO    = expenseDAO;
        this.notifications = notifications;
        this.categoryService = categoryService;
    }

    public Expense addExpense(int userId, int categoryId, BigDecimal amount,
                              String description, LocalDate date)
            throws InvalidInputException, DatabaseException {

        validate(amount, date);

        Expense e = new Expense(userId, categoryId, amount, description, date);
        expenseDAO.insert(e);

        // Fire-and-forget budget check. The notification worker re-runs the
        // monthly report and prints an alert only if a limit was crossed.
        if (notifications != null) {
            notifications.submit(new NotificationService.BudgetCheckEvent(
                    userId, date.getMonthValue(), date.getYear()));
        }
        return e;
    }

    public void updateExpense(int expenseId, int userId, int categoryId,
                              BigDecimal amount, String description, LocalDate date)
            throws InvalidInputException, DatabaseException {

        validate(amount, date);

        Expense existing = expenseDAO.findById(expenseId, userId)
                .orElseThrow(() -> new InvalidInputException(
                        "No expense with id " + expenseId + " for this user"));

        existing.setCategoryId(categoryId);
        existing.setAmount(amount);
        existing.setDescription(description);
        existing.setExpenseDate(date);

        if (!expenseDAO.update(existing)) {
            throw new DatabaseException("Update failed for expense id " + expenseId);
        }
    }

    public void deleteExpense(int expenseId, int userId)
            throws InvalidInputException, DatabaseException {

        if (!expenseDAO.delete(expenseId, userId)) {
            throw new InvalidInputException(
                    "No expense with id " + expenseId + " for this user");
        }
    }

    public List<Expense> listExpenses(int userId) throws DatabaseException {
        return expenseDAO.findByUser(userId);
    }

    public List<Expense> listExpensesBetween(int userId, LocalDate from, LocalDate to)
            throws InvalidInputException, DatabaseException {

        if (from == null || to == null) {
            throw new InvalidInputException("Both 'from' and 'to' dates are required");
        }
        if (from.isAfter(to)) {
            throw new InvalidInputException("'from' date cannot be after 'to' date");
        }
        return expenseDAO.findByUserBetween(userId, from, to);
    }

    /**
     * Search with arbitrary criteria. Null filter means "no constraints".
     * Validates the few invariants the DAO can't enforce on its own
     * (from &lt;= to, minAmount &lt;= maxAmount); other validation is the UI's job.
     */
    public List<Expense> searchExpenses(int userId, ExpenseFilter filter)
            throws InvalidInputException, DatabaseException {

        if (filter != null) {
            if (filter.from() != null && filter.to() != null
                    && filter.from().isAfter(filter.to())) {
                throw new InvalidInputException("'from' date cannot be after 'to' date");
            }
            if (filter.minAmount() != null && filter.maxAmount() != null
                    && filter.minAmount().compareTo(filter.maxAmount()) > 0) {
                throw new InvalidInputException(
                        "Minimum amount cannot be greater than maximum amount");
            }
        }
        return expenseDAO.search(userId, filter == null ? ExpenseFilter.none() : filter);
    }

    public Optional<Expense> getExpense(int expenseId, int userId) throws DatabaseException {
        return expenseDAO.findById(expenseId, userId);
    }

    private void validate(BigDecimal amount, LocalDate date) throws InvalidInputException {
        InputValidator.requirePositiveAmount(amount);
        InputValidator.requireNotFuture(date);
    }

    // ---------------------------------------------------------------------
    // CSV bulk import
    //
    // Strategy: parse and validate every line first. Insert all valid rows
    // in ONE JDBC transaction so a download interruption mid-upload doesn't
    // leave the DB half-populated. Skipped rows are reported back with a
    // 1-based line number that matches the user's spreadsheet.
    //
    // Expected header (case-insensitive on the column names):
    //     date,category,amount,description
    // ---------------------------------------------------------------------

    public CsvImportResult importCsv(int userId, Reader csvReader)
            throws DatabaseException {

        if (categoryService == null) {
            throw new IllegalStateException(
                    "CSV import needs a CategoryService - wire one via the 3-arg constructor");
        }

        List<CsvImportResult.RowError> errors = new ArrayList<>();
        List<Expense> ready = new ArrayList<>();

        try (BufferedReader br = new BufferedReader(csvReader)) {
            String header = br.readLine();
            if (header == null) {
                errors.add(new CsvImportResult.RowError(0, "File is empty", ""));
                return new CsvImportResult(0, errors);
            }
            // Validate header columns; we don't actually trust their order
            // beyond the well-known one to keep parsing simple.
            List<String> headerCols;
            try {
                headerCols = Csv.parseLine(header);
            } catch (IllegalArgumentException ex) {
                errors.add(new CsvImportResult.RowError(1,
                        "Bad header: " + ex.getMessage(), header));
                return new CsvImportResult(0, errors);
            }
            if (headerCols.size() < 3
                    || !headerCols.get(0).trim().equalsIgnoreCase("date")
                    || !headerCols.get(1).trim().equalsIgnoreCase("category")
                    || !headerCols.get(2).trim().equalsIgnoreCase("amount")) {
                errors.add(new CsvImportResult.RowError(1,
                        "Expected header: date,category,amount,description", header));
                return new CsvImportResult(0, errors);
            }

            int lineNo = 1; // header was line 1
            String line;
            while ((line = br.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) continue;

                List<String> cells;
                try {
                    cells = Csv.parseLine(line);
                } catch (IllegalArgumentException ex) {
                    errors.add(new CsvImportResult.RowError(lineNo, ex.getMessage(), line));
                    continue;
                }
                if (cells.size() < 3) {
                    errors.add(new CsvImportResult.RowError(lineNo,
                            "Need at least date,category,amount", line));
                    continue;
                }

                String dateStr = cells.get(0).trim();
                String catStr  = cells.get(1).trim();
                String amtStr  = cells.get(2).trim();
                String desc    = cells.size() > 3 ? cells.get(3) : null;

                LocalDate date;
                BigDecimal amount;
                Category cat;
                try {
                    date = LocalDate.parse(dateStr);
                    amount = new BigDecimal(amtStr);
                    cat = categoryService.requireByName(catStr);
                    validate(amount, date);
                } catch (DateTimeParseException ex) {
                    errors.add(new CsvImportResult.RowError(lineNo,
                            "Bad date: " + dateStr + " (use YYYY-MM-DD)", line));
                    continue;
                } catch (NumberFormatException ex) {
                    errors.add(new CsvImportResult.RowError(lineNo,
                            "Bad amount: " + amtStr, line));
                    continue;
                } catch (InvalidInputException ex) {
                    errors.add(new CsvImportResult.RowError(lineNo, ex.getMessage(), line));
                    continue;
                }

                Expense e = new Expense(userId, cat.getCategoryId(),
                        amount, desc == null || desc.isBlank() ? null : desc, date);
                ready.add(e);
            }
        } catch (IOException ex) {
            throw new DatabaseException("Failed to read CSV upload", ex);
        }

        // Insert everything that parsed cleanly in a single transaction so a
        // mid-stream DB hiccup rolls back the whole batch.
        int inserted = 0;
        if (!ready.isEmpty()) {
            Connection conn = null;
            try {
                conn = DBConnection.getConnection();
                conn.setAutoCommit(false);
                for (Expense e : ready) {
                    expenseDAO.insert(conn, e);
                    inserted++;
                }
                conn.commit();
            } catch (SQLException sqle) {
                rollbackQuietly(conn);
                throw new DatabaseException("Bulk insert failed", sqle);
            } catch (DatabaseException dbe) {
                rollbackQuietly(conn);
                throw dbe;
            } finally {
                closeQuietly(conn);
            }
        }
        return new CsvImportResult(inserted, errors);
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

package com.expensetracker.service;

import com.expensetracker.dao.LedgerEntryDAO;
import com.expensetracker.dao.LedgerFilter;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.LedgerEntry;
import com.expensetracker.model.LedgerEntry.Direction;
import com.expensetracker.model.LedgerEntry.Status;
import com.expensetracker.util.InputValidator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Business logic for the People Ledger.
 *
 * Owns validation (no negative amounts, no empty person name, no future dates)
 * and the {@link LedgerSummary} dashboard aggregate. The web layer never
 * touches the DAO directly so we can later add caching, events or audit
 * here without changing servlets.
 */
public class LedgerService {

    /** Hard cap to keep absurd values out of the DB; matches VARCHAR(120). */
    private static final int MAX_NAME_LEN = 120;
    private static final int MAX_NOTE_LEN = 500;

    private final LedgerEntryDAO dao;

    public LedgerService(LedgerEntryDAO dao) {
        this.dao = dao;
    }

    // ---------------------------------------------------------------- create

    public LedgerEntry create(int userId, String personName, BigDecimal amount,
                              Direction direction, LocalDate txnDate,
                              LocalDate dueDate, String note)
            throws InvalidInputException, DatabaseException {

        validate(personName, amount, direction, txnDate, dueDate, note);

        LedgerEntry e = new LedgerEntry();
        e.setUserId(userId);
        e.setPersonName(personName.trim());
        e.setAmount(amount);
        e.setDirection(direction);
        e.setTxnDate(txnDate);
        e.setDueDate(dueDate);
        e.setNote(blankToNull(note));
        e.setStatus(Status.PENDING);
        dao.insert(e);
        return e;
    }

    // ---------------------------------------------------------------- update

    public void update(int userId, int ledgerId, String personName, BigDecimal amount,
                       Direction direction, LocalDate txnDate,
                       LocalDate dueDate, String note)
            throws InvalidInputException, DatabaseException {

        validate(personName, amount, direction, txnDate, dueDate, note);

        // Ownership check - findById is already scoped to user_id, so a foreign
        // id simply returns empty.
        LedgerEntry existing = dao.findById(ledgerId, userId)
                .orElseThrow(() -> new InvalidInputException(
                        "No ledger entry with id " + ledgerId + " for this user"));

        existing.setPersonName(personName.trim());
        existing.setAmount(amount);
        existing.setDirection(direction);
        existing.setTxnDate(txnDate);
        existing.setDueDate(dueDate);
        existing.setNote(blankToNull(note));

        if (!dao.update(existing)) {
            throw new DatabaseException("Update affected 0 rows for ledger id=" + ledgerId);
        }
    }

    // ---------------------------------------------------------------- delete

    public void delete(int userId, int ledgerId)
            throws InvalidInputException, DatabaseException {
        if (!dao.delete(ledgerId, userId)) {
            throw new InvalidInputException(
                    "No ledger entry with id " + ledgerId + " for this user");
        }
    }

    // -------------------------------------------------------------- settle

    public void markSettled(int userId, int ledgerId)
            throws InvalidInputException, DatabaseException {
        if (!dao.updateStatus(ledgerId, userId, Status.SETTLED)) {
            throw new InvalidInputException(
                    "No ledger entry with id " + ledgerId + " for this user");
        }
    }

    public void reopen(int userId, int ledgerId)
            throws InvalidInputException, DatabaseException {
        if (!dao.updateStatus(ledgerId, userId, Status.PENDING)) {
            throw new InvalidInputException(
                    "No ledger entry with id " + ledgerId + " for this user");
        }
    }

    // ---------------------------------------------------------------- read

    public Optional<LedgerEntry> findById(int userId, int ledgerId) throws DatabaseException {
        return dao.findById(ledgerId, userId);
    }

    public List<LedgerEntry> list(int userId, LedgerFilter filter) throws DatabaseException {
        return dao.findByUser(userId, filter == null ? new LedgerFilter() : filter);
    }

    public LedgerSummary summary(int userId) throws DatabaseException {
        Map<Direction, BigDecimal> totals = dao.pendingTotalsByDirection(userId);
        return new LedgerSummary(
                totals.getOrDefault(Direction.GIVE, BigDecimal.ZERO),  // I gave   -> receivable
                totals.getOrDefault(Direction.TAKE, BigDecimal.ZERO)); // I took   -> payable
    }

    // ------------------------------------------------------------- helpers

    private static void validate(String personName, BigDecimal amount, Direction direction,
                                 LocalDate txnDate, LocalDate dueDate, String note)
            throws InvalidInputException {

        InputValidator.requireNonBlank(personName, "Person name");
        if (personName.trim().length() > MAX_NAME_LEN) {
            throw new InvalidInputException(
                    "Person name must be at most " + MAX_NAME_LEN + " characters");
        }
        InputValidator.requirePositiveAmount(amount);
        if (direction == null) {
            throw new InvalidInputException("Direction (give / take) is required");
        }
        InputValidator.requireNotFuture(txnDate);
        if (dueDate != null && dueDate.isBefore(txnDate)) {
            throw new InvalidInputException(
                    "Return-by date cannot be before the transaction date.");
        }
        if (note != null && note.length() > MAX_NOTE_LEN) {
            throw new InvalidInputException(
                    "Note must be at most " + MAX_NOTE_LEN + " characters");
        }
    }

    private static String blankToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}

package com.expensetracker.dao;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.LedgerEntry;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Data-access for the People Ledger. All queries are scoped to a user_id
 * so callers can never accidentally leak another user's data.
 */
public interface LedgerEntryDAO {

    void insert(LedgerEntry e) throws DatabaseException;

    /** Full edit: amount / person / direction / date / note. Scoped to user. */
    boolean update(LedgerEntry e) throws DatabaseException;

    boolean delete(int ledgerId, int userId) throws DatabaseException;

    /** Flip status to SETTLED (or back to PENDING) and stamp settled_at. */
    boolean updateStatus(int ledgerId, int userId, LedgerEntry.Status status)
            throws DatabaseException;

    Optional<LedgerEntry> findById(int ledgerId, int userId) throws DatabaseException;

    List<LedgerEntry> findByUser(int userId, LedgerFilter filter) throws DatabaseException;

    /**
     * Aggregated totals of PENDING entries, keyed by direction.
     * Map contains both keys with zero defaults so callers don't need null checks.
     */
    Map<LedgerEntry.Direction, BigDecimal> pendingTotalsByDirection(int userId)
            throws DatabaseException;
}

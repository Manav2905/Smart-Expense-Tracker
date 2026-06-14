package com.expensetracker.service;

import com.expensetracker.dao.AuditDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.AuditEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AuditService must NEVER let an audit failure break the calling user's
 * operation. These tests pin down two behaviours:
 *   1. happy path - the event is passed straight through to the DAO
 *   2. DAO blows up - record() swallows the exception and the caller
 *      sees no error (returning from record() normally is the contract).
 */
class AuditServiceTest {

    @Test
    void recordForwardsTheEventToTheDao() {
        RecordingDAO dao = new RecordingDAO();
        AuditService svc = new AuditService(dao);

        svc.record(42, "LOGIN_OK", "ip=127.0.0.1");

        assertEquals(1, dao.inserted.size());
        AuditEvent saved = dao.inserted.get(0);
        assertEquals(Integer.valueOf(42),   saved.getUserId());
        assertEquals("LOGIN_OK",            saved.getAction());
        assertEquals("ip=127.0.0.1",        saved.getDetail());
    }

    @Test
    void recordAcceptsNullUserIdForAnonymousEvents() {
        RecordingDAO dao = new RecordingDAO();
        AuditService svc = new AuditService(dao);

        svc.record(null, "LOGIN_FAIL", "user=ghost ip=10.0.0.1");

        assertNull(dao.inserted.get(0).getUserId(),
                "failed-login events have no known user");
    }

    @Test
    void recordSwallowsDaoFailureSoCallerKeepsRunning() {
        AuditService svc = new AuditService(new ThrowingDAO());
        // Must NOT throw - the contract is "audit is best-effort".
        assertDoesNotThrow(() -> svc.record(1, "REGISTER", "x"));
    }

    @Test
    void recentSwallowsDaoFailureByReturningEmptyList() {
        AuditService svc = new AuditService(new ThrowingDAO());
        assertEquals(Collections.emptyList(), svc.recent(10));
    }

    @Test
    void detailIsTruncatedToColumnWidth() {
        RecordingDAO dao = new RecordingDAO();
        AuditService svc = new AuditService(dao);

        // Build a 400-char string; the DAO column is VARCHAR(255), so the
        // service trims defensively to avoid SQL-level truncation errors.
        String big = "x".repeat(400);
        svc.record(1, "BIG", big);

        assertEquals(255, dao.inserted.get(0).getDetail().length(),
                "AuditService should clamp detail at 255 chars");
    }

    // ------------------------------------------------------------------ fakes

    private static final class RecordingDAO implements AuditDAO {
        final List<AuditEvent> inserted = new ArrayList<>();
        @Override public void insert(AuditEvent event) { inserted.add(event); }
        @Override public List<AuditEvent> findRecent(int limit) { return inserted; }
    }

    private static final class ThrowingDAO implements AuditDAO {
        @Override public void insert(AuditEvent event) throws DatabaseException {
            throw new DatabaseException("simulated DB failure");
        }
        @Override public List<AuditEvent> findRecent(int limit) throws DatabaseException {
            throw new DatabaseException("simulated DB failure");
        }
    }
}

package com.expensetracker.service;

import com.expensetracker.dao.AuditDAO;
import com.expensetracker.model.AuditEvent;

import java.util.Collections;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Thin facade around AuditDAO. The record-an-event call is allowed to fail
 * silently because audit logging should never break a user-visible operation
 * (a SQL hiccup on AuditLog must not prevent the user from logging in).
 * We log the failure to the JUL logger so it still shows up in server logs.
 *
 * Common action codes used by the rest of the app:
 *   LOGIN_OK         - successful authentication
 *   LOGIN_FAIL       - rejected credentials
 *   REGISTER         - new account created
 *   LOGOUT           - session destroyed
 *   ADMIN_TOGGLE     - one user toggled another user's admin flag
 *   PWD_RESET_REQ    - user asked for a reset token
 *   PWD_RESET_DONE   - token consumed, password changed
 */
public class AuditService {

    private static final Logger LOG = Logger.getLogger(AuditService.class.getName());

    private final AuditDAO auditDAO;

    public AuditService(AuditDAO auditDAO) {
        this.auditDAO = auditDAO;
    }

    public void record(Integer userId, String action, String detail) {
        try {
            auditDAO.insert(new AuditEvent(userId, action, trim(detail)));
        } catch (Exception ex) {
            // never throw from here
            LOG.log(Level.WARNING, "Audit insert failed: " + action, ex);
        }
    }

    public List<AuditEvent> recent(int limit) {
        try {
            return auditDAO.findRecent(limit);
        } catch (Exception ex) {
            LOG.log(Level.WARNING, "Audit read failed", ex);
            return Collections.emptyList();
        }
    }

    private static String trim(String s) {
        if (s == null) return null;
        return s.length() > 255 ? s.substring(0, 255) : s;
    }
}

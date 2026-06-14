package com.expensetracker.dao;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.AuditEvent;

import java.util.List;

public interface AuditDAO {

    void insert(AuditEvent event) throws DatabaseException;

    /** Most-recent first, capped at {@code limit}. */
    List<AuditEvent> findRecent(int limit) throws DatabaseException;
}

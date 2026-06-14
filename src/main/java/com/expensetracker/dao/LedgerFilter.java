package com.expensetracker.dao;

import com.expensetracker.model.LedgerEntry.Direction;
import com.expensetracker.model.LedgerEntry.Status;

import java.time.LocalDate;

/**
 * Filter parameters for {@link LedgerEntryDAO#findByUser(int, LedgerFilter)}.
 * Every field is optional; null = "don't filter on this".
 *
 * Mutable so the servlet can populate it field-by-field from request params.
 */
public class LedgerFilter {

    private Direction direction;       // GIVE / TAKE / null = both
    private Status    status;          // PENDING / SETTLED / null = both
    private String    person;          // partial match, case-insensitive
    private LocalDate happenedSince;   // txn_date >= this (inclusive)
    private LocalDate dueBy;           // due_date <= this (inclusive)
    private String    search;          // matches person OR note

    public Direction getDirection()           { return direction; }
    public void setDirection(Direction v)     { this.direction = v; }

    public Status getStatus()                 { return status; }
    public void setStatus(Status v)           { this.status = v; }

    public String getPerson()                 { return person; }
    public void setPerson(String v)           { this.person = (v == null || v.isBlank()) ? null : v.trim(); }

    public LocalDate getHappenedSince()       { return happenedSince; }
    public void setHappenedSince(LocalDate v) { this.happenedSince = v; }

    public LocalDate getDueBy()               { return dueBy; }
    public void setDueBy(LocalDate v)         { this.dueBy = v; }

    public String getSearch()                 { return search; }
    public void setSearch(String v)           { this.search = (v == null || v.isBlank()) ? null : v.trim(); }

    public boolean isEmpty() {
        return direction == null && status == null && person == null
                && happenedSince == null && dueBy == null && search == null;
    }
}

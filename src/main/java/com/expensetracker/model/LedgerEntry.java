package com.expensetracker.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One row in the People Ledger - money the user gave to OR took from another person.
 *
 * direction = GIVE  -> user lent money out (a receivable; money to come back)
 * direction = TAKE  -> user borrowed money (a payable;  money to pay back)
 * status    = PENDING (open) or SETTLED (closed).
 *
 * JavaBean style (mutable, no-arg ctor + getters/setters) so the JSPs can
 * read it through plain JSTL EL like the other models.
 */
public class LedgerEntry {

    public enum Direction {
        GIVE,   // I gave money out  -> I have to RECEIVE it back
        TAKE;   // I took money in   -> I have to GIVE   it back

        public String label() {
            return this == GIVE ? "Money I gave (to receive)" : "Money I took (to pay back)";
        }
    }

    public enum Status {
        PENDING, SETTLED
    }

    private Integer       ledgerId;
    private Integer       userId;
    private String        personName;
    private BigDecimal    amount;
    private Direction     direction;
    private LocalDate     txnDate;     // when the money was actually given / taken
    private LocalDate     dueDate;     // when it should be returned by (optional)
    private String        note;
    private Status        status = Status.PENDING;
    private LocalDateTime createdAt;
    private LocalDateTime settledAt;

    public LedgerEntry() {}

    public Integer getLedgerId()                  { return ledgerId; }
    public void setLedgerId(Integer v)            { this.ledgerId = v; }

    public Integer getUserId()                    { return userId; }
    public void setUserId(Integer v)              { this.userId = v; }

    public String getPersonName()                 { return personName; }
    public void setPersonName(String v)           { this.personName = v; }

    public BigDecimal getAmount()                 { return amount; }
    public void setAmount(BigDecimal v)           { this.amount = v; }

    public Direction getDirection()               { return direction; }
    public void setDirection(Direction v)         { this.direction = v; }

    public LocalDate getTxnDate()                 { return txnDate; }
    public void setTxnDate(LocalDate v)           { this.txnDate = v; }

    public LocalDate getDueDate()                 { return dueDate; }
    public void setDueDate(LocalDate v)           { this.dueDate = v; }

    public String getNote()                       { return note; }
    public void setNote(String v)                 { this.note = v; }

    public Status getStatus()                     { return status; }
    public void setStatus(Status v)               { this.status = v; }

    public LocalDateTime getCreatedAt()           { return createdAt; }
    public void setCreatedAt(LocalDateTime v)     { this.createdAt = v; }

    public LocalDateTime getSettledAt()           { return settledAt; }
    public void setSettledAt(LocalDateTime v)     { this.settledAt = v; }

    // Convenience flags for JSP EL: ${e.give}, ${e.pending}
    public boolean isGive()    { return direction == Direction.GIVE; }
    public boolean isTake()    { return direction == Direction.TAKE; }
    public boolean isPending() { return status    == Status.PENDING; }
    public boolean isSettled() { return status    == Status.SETTLED; }

    /** Pending entry whose due date is in the past. */
    public boolean isOverdue() {
        return isPending() && dueDate != null && dueDate.isBefore(LocalDate.now());
    }
}

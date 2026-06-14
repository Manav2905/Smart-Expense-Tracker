package com.expensetracker.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A rule that says "create an expense like this every N days/weeks/months".
 *
 * The scheduler reads rules whose {@code nextDue} is on or before today,
 * inserts an Expense, then advances {@code nextDue} by {@link Cadence}.
 *
 * JavaBean style (mutable, no-arg constructor + getters/setters) to match
 * Expense / Budget so the same JSTL EL patterns work for it.
 */
public class RecurringExpense {

    public enum Cadence {
        DAILY, WEEKLY, MONTHLY;

        /** Pure: given a starting date, return the next-due date for this cadence. */
        public LocalDate advance(LocalDate from) {
            return switch (this) {
                case DAILY   -> from.plusDays(1);
                case WEEKLY  -> from.plusWeeks(1);
                case MONTHLY -> from.plusMonths(1);
            };
        }
    }

    private Integer recurringId;
    private Integer userId;
    private Integer categoryId;
    private String  categoryName;       // populated by JOIN queries
    private BigDecimal amount;
    private String  description;
    private Cadence cadence;
    private LocalDate nextDue;
    private LocalDate lastRun;          // null until the first run
    private boolean active = true;
    private LocalDateTime createdAt;

    public RecurringExpense() {}

    public Integer getRecurringId()              { return recurringId; }
    public void setRecurringId(Integer v)        { this.recurringId = v; }

    public Integer getUserId()                   { return userId; }
    public void setUserId(Integer v)             { this.userId = v; }

    public Integer getCategoryId()               { return categoryId; }
    public void setCategoryId(Integer v)         { this.categoryId = v; }

    public String getCategoryName()              { return categoryName; }
    public void setCategoryName(String v)        { this.categoryName = v; }

    public BigDecimal getAmount()                { return amount; }
    public void setAmount(BigDecimal v)          { this.amount = v; }

    public String getDescription()               { return description; }
    public void setDescription(String v)         { this.description = v; }

    public Cadence getCadence()                  { return cadence; }
    public void setCadence(Cadence v)            { this.cadence = v; }

    public LocalDate getNextDue()                { return nextDue; }
    public void setNextDue(LocalDate v)          { this.nextDue = v; }

    public LocalDate getLastRun()                { return lastRun; }
    public void setLastRun(LocalDate v)          { this.lastRun = v; }

    public boolean isActive()                    { return active; }
    public void setActive(boolean v)             { this.active = v; }

    public LocalDateTime getCreatedAt()          { return createdAt; }
    public void setCreatedAt(LocalDateTime v)    { this.createdAt = v; }
}

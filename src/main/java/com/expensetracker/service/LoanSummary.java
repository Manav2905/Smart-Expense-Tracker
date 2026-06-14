package com.expensetracker.service;

import java.math.BigDecimal;

/** Immutable dashboard rollup for the Loans page. */
public class LoanSummary {

    private final int        totalLoans;
    private final int        activeLoans;
    private final BigDecimal totalOutstanding;
    private final BigDecimal monthlyEmiBurden;

    public LoanSummary(int totalLoans, int activeLoans,
                       BigDecimal totalOutstanding, BigDecimal monthlyEmiBurden) {
        this.totalLoans       = totalLoans;
        this.activeLoans      = activeLoans;
        this.totalOutstanding = totalOutstanding == null ? BigDecimal.ZERO : totalOutstanding;
        this.monthlyEmiBurden = monthlyEmiBurden == null ? BigDecimal.ZERO : monthlyEmiBurden;
    }

    public int getTotalLoans()               { return totalLoans; }
    public int getActiveLoans()              { return activeLoans; }
    public BigDecimal getTotalOutstanding()  { return totalOutstanding; }
    public BigDecimal getMonthlyEmiBurden()  { return monthlyEmiBurden; }
}

package com.expensetracker.service;

import java.math.BigDecimal;

/**
 * Dashboard summary for the People Ledger.
 *
 * receivableTotal = sum of PENDING entries with direction = GIVE (money owed to me)
 * payableTotal    = sum of PENDING entries with direction = TAKE (money I owe)
 * netBalance      = receivableTotal - payableTotal
 *                   (positive = others owe me overall, negative = I owe overall)
 */
public final class LedgerSummary {

    private final BigDecimal receivableTotal;
    private final BigDecimal payableTotal;

    public LedgerSummary(BigDecimal receivableTotal, BigDecimal payableTotal) {
        this.receivableTotal = receivableTotal == null ? BigDecimal.ZERO : receivableTotal;
        this.payableTotal    = payableTotal    == null ? BigDecimal.ZERO : payableTotal;
    }

    public BigDecimal getReceivableTotal() { return receivableTotal; }
    public BigDecimal getPayableTotal()    { return payableTotal; }
    public BigDecimal getNetBalance()      { return receivableTotal.subtract(payableTotal); }
    public boolean    isInFavour()         { return getNetBalance().signum() >= 0; }
}

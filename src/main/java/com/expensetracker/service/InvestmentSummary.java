package com.expensetracker.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Immutable dashboard rollup for the Investments page. */
public class InvestmentSummary {

    private final int        holdings;
    private final BigDecimal invested;
    private final BigDecimal currentValue;

    public InvestmentSummary(int holdings, BigDecimal invested, BigDecimal currentValue) {
        this.holdings     = holdings;
        this.invested     = invested     == null ? BigDecimal.ZERO : invested;
        this.currentValue = currentValue == null ? BigDecimal.ZERO : currentValue;
    }

    public int        getHoldings()     { return holdings; }
    public BigDecimal getInvested()     { return invested; }
    public BigDecimal getCurrentValue() { return currentValue; }

    public BigDecimal getProfitLoss() {
        return currentValue.subtract(invested).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal getProfitLossPercent() {
        if (invested.signum() == 0) return BigDecimal.ZERO;
        return getProfitLoss()
                .multiply(BigDecimal.valueOf(100))
                .divide(invested, 2, RoundingMode.HALF_UP);
    }

    public boolean isProfit() { return getProfitLoss().signum() >= 0; }
}

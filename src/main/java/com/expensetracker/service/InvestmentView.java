package com.expensetracker.service;

import com.expensetracker.model.Investment;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * View-model of one investment + its computed performance numbers.
 * Built fresh on every page render so live prices are always current.
 */
public class InvestmentView {

    private final Investment investment;
    private final BigDecimal currentPrice;     // per unit
    private final boolean    isLive;           // true = from API, false = manual / unavailable
    private final boolean    livePriceMissing; // true if a ticker was set but the API failed

    public InvestmentView(Investment investment, BigDecimal currentPrice,
                          boolean isLive, boolean livePriceMissing) {
        this.investment        = investment;
        this.currentPrice      = currentPrice;
        this.isLive            = isLive;
        this.livePriceMissing  = livePriceMissing;
    }

    public Investment getInvestment()        { return investment; }
    public BigDecimal getCurrentPrice()      { return currentPrice; }
    public boolean    isLive()               { return isLive; }
    public boolean    isLivePriceMissing()   { return livePriceMissing; }

    public BigDecimal getInvestedAmount() { return investment.getInvestedAmount(); }

    public BigDecimal getCurrentValue() {
        if (currentPrice == null || investment.getQuantity() == null) {
            return investment.getInvestedAmount();
        }
        return currentPrice.multiply(investment.getQuantity()).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal getProfitLoss() {
        return getCurrentValue().subtract(getInvestedAmount()).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal getProfitLossPercent() {
        BigDecimal cost = getInvestedAmount();
        if (cost.signum() == 0) return BigDecimal.ZERO;
        return getProfitLoss()
                .multiply(BigDecimal.valueOf(100))
                .divide(cost, 2, RoundingMode.HALF_UP);
    }

    public boolean isProfit() { return getProfitLoss().signum() >= 0; }
}

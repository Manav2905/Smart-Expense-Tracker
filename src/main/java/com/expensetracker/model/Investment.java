package com.expensetracker.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One investment holding - stock, mutual fund, IPO, ETF, etc.
 *
 * If {@code tickerSymbol} is set (e.g. RELIANCE.NS, AAPL) the application
 * fetches a live market price; otherwise the user enters {@code manualPrice}
 * themselves. Profit / loss is always computed at view time so it stays fresh.
 */
public class Investment {

    private Integer       investmentId;
    private Integer       userId;
    private String        assetName;
    private String        tickerSymbol;        // null -> manual pricing
    private String        investmentType;      // Stock / IPO / Mutual Fund / ETF / Crypto / Other
    private BigDecimal    quantity;
    private BigDecimal    purchasePrice;       // per unit
    private LocalDate     purchaseDate;
    private BigDecimal    manualPrice;         // per unit, used when no ticker
    private String        note;
    private LocalDateTime createdAt;

    public Investment() {}

    public Integer getInvestmentId()              { return investmentId; }
    public void setInvestmentId(Integer v)        { this.investmentId = v; }
    public Integer getUserId()                    { return userId; }
    public void setUserId(Integer v)              { this.userId = v; }
    public String getAssetName()                  { return assetName; }
    public void setAssetName(String v)            { this.assetName = v; }
    public String getTickerSymbol()               { return tickerSymbol; }
    public void setTickerSymbol(String v)         { this.tickerSymbol = v; }
    public String getInvestmentType()             { return investmentType; }
    public void setInvestmentType(String v)       { this.investmentType = v; }
    public BigDecimal getQuantity()               { return quantity; }
    public void setQuantity(BigDecimal v)         { this.quantity = v; }
    public BigDecimal getPurchasePrice()          { return purchasePrice; }
    public void setPurchasePrice(BigDecimal v)    { this.purchasePrice = v; }
    public LocalDate getPurchaseDate()            { return purchaseDate; }
    public void setPurchaseDate(LocalDate v)      { this.purchaseDate = v; }
    public BigDecimal getManualPrice()            { return manualPrice; }
    public void setManualPrice(BigDecimal v)      { this.manualPrice = v; }
    public String getNote()                       { return note; }
    public void setNote(String v)                 { this.note = v; }
    public LocalDateTime getCreatedAt()           { return createdAt; }
    public void setCreatedAt(LocalDateTime v)     { this.createdAt = v; }

    public boolean hasTicker() {
        return tickerSymbol != null && !tickerSymbol.isBlank();
    }

    /** JavaBean-style alias so JSP EL ({@code ${inv.hasTicker}}) can find it. */
    public boolean isHasTicker() { return hasTicker(); }

    /** Total cost basis = quantity * purchase price. */
    public BigDecimal getInvestedAmount() {
        if (quantity == null || purchasePrice == null) return BigDecimal.ZERO;
        return quantity.multiply(purchasePrice);
    }
}

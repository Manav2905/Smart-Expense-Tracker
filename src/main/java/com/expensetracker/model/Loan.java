package com.expensetracker.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

/**
 * One loan/EMI record - e.g. "HDFC Home Loan, &#8377;25 L @ 8.4% for 20 years".
 *
 * The schedule is amortised on the standard EMI formula at create time so we
 * can show "you have N EMIs left and Y remaining principal" without storing a
 * row per month. {@code emisPaid} is bumped each time the user clicks
 * "Mark this month paid" and {@code lastPaidMonth} pins the month it covers.
 */
public class Loan {

    public enum Status { ACTIVE, CLOSED }

    private static final DateTimeFormatter YM = DateTimeFormatter.ofPattern("yyyy-MM");

    private Integer       loanId;
    private Integer       userId;
    private String        loanType;        // Home / Car / Personal / Education / Other
    private String        bankName;
    private BigDecimal    principalAmount;
    private BigDecimal    interestRate;    // annual %, e.g. 8.40
    private Integer       tenureMonths;
    private LocalDate     startDate;
    private BigDecimal    emiAmount;
    private Integer       emisPaid = 0;
    private String        lastPaidMonth;   // "YYYY-MM" or null
    private Status        status = Status.ACTIVE;
    private String        note;
    private LocalDateTime createdAt;

    public Loan() {}

    public Integer getLoanId()               { return loanId; }
    public void setLoanId(Integer v)         { this.loanId = v; }
    public Integer getUserId()               { return userId; }
    public void setUserId(Integer v)         { this.userId = v; }
    public String getLoanType()              { return loanType; }
    public void setLoanType(String v)        { this.loanType = v; }
    public String getBankName()              { return bankName; }
    public void setBankName(String v)        { this.bankName = v; }
    public BigDecimal getPrincipalAmount()   { return principalAmount; }
    public void setPrincipalAmount(BigDecimal v) { this.principalAmount = v; }
    public BigDecimal getInterestRate()      { return interestRate; }
    public void setInterestRate(BigDecimal v){ this.interestRate = v; }
    public Integer getTenureMonths()         { return tenureMonths; }
    public void setTenureMonths(Integer v)   { this.tenureMonths = v; }
    public LocalDate getStartDate()          { return startDate; }
    public void setStartDate(LocalDate v)    { this.startDate = v; }
    public BigDecimal getEmiAmount()         { return emiAmount; }
    public void setEmiAmount(BigDecimal v)   { this.emiAmount = v; }
    public Integer getEmisPaid()             { return emisPaid; }
    public void setEmisPaid(Integer v)       { this.emisPaid = v; }
    public String getLastPaidMonth()         { return lastPaidMonth; }
    public void setLastPaidMonth(String v)   { this.lastPaidMonth = v; }
    public Status getStatus()                { return status; }
    public void setStatus(Status v)          { this.status = v; }
    public String getNote()                  { return note; }
    public void setNote(String v)            { this.note = v; }
    public LocalDateTime getCreatedAt()      { return createdAt; }
    public void setCreatedAt(LocalDateTime v){ this.createdAt = v; }

    // -------------------------------------------------------- derived fields

    /** End date of the loan (start + tenure months, minus one day for inclusivity feel). */
    public LocalDate getEndDate() {
        if (startDate == null || tenureMonths == null) return null;
        return startDate.plusMonths(tenureMonths);
    }

    public int getEmisRemaining() {
        if (tenureMonths == null) return 0;
        int p = emisPaid == null ? 0 : emisPaid;
        return Math.max(0, tenureMonths - p);
    }

    /** Sum of all EMIs the user will pay if they ride the loan to term. */
    public BigDecimal getTotalPayable() {
        if (emiAmount == null || tenureMonths == null) return BigDecimal.ZERO;
        return emiAmount.multiply(BigDecimal.valueOf(tenureMonths));
    }

    public BigDecimal getTotalInterest() {
        if (principalAmount == null) return BigDecimal.ZERO;
        return getTotalPayable().subtract(principalAmount).max(BigDecimal.ZERO);
    }

    public BigDecimal getPaidAmount() {
        if (emiAmount == null) return BigDecimal.ZERO;
        int p = emisPaid == null ? 0 : emisPaid;
        return emiAmount.multiply(BigDecimal.valueOf(p));
    }

    /** Outstanding = remaining EMIs * EMI (a simple, honest number; not amortised principal-only). */
    public BigDecimal getOutstandingAmount() {
        if (emiAmount == null) return BigDecimal.ZERO;
        return emiAmount.multiply(BigDecimal.valueOf(getEmisRemaining()));
    }

    public int getProgressPercent() {
        if (tenureMonths == null || tenureMonths == 0) return 0;
        int p = emisPaid == null ? 0 : emisPaid;
        return Math.min(100, Math.max(0, (int) Math.round(100.0 * p / tenureMonths)));
    }

    /** True if the EMI for the current calendar month has already been logged. */
    public boolean isPaidThisMonth() {
        if (lastPaidMonth == null) return false;
        return lastPaidMonth.equals(YearMonth.now().format(YM));
    }

    public boolean isActive() { return status == Status.ACTIVE; }
}

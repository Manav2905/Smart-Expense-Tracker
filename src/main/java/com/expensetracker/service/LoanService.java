package com.expensetracker.service;

import com.expensetracker.dao.LoanDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.Loan;
import com.expensetracker.model.Loan.Status;
import com.expensetracker.util.InputValidator;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * Loan / EMI business logic. Owns the standard EMI formula and the small
 * summary used by the dashboard cards.
 */
public class LoanService {

    private static final DateTimeFormatter YM = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final MathContext MC = new MathContext(20);

    private final LoanDAO dao;

    public LoanService(LoanDAO dao) { this.dao = dao; }

    // -------------------------------------------------------------- create
    public Loan create(int userId, String loanType, String bankName,
                       BigDecimal principal, BigDecimal annualRatePct,
                       int tenureMonths, LocalDate startDate, String note)
            throws InvalidInputException, DatabaseException {

        validate(loanType, bankName, principal, annualRatePct, tenureMonths, startDate, note);

        BigDecimal emi = computeEmi(principal, annualRatePct, tenureMonths);

        Loan l = new Loan();
        l.setUserId(userId);
        l.setLoanType(loanType.trim());
        l.setBankName(bankName.trim());
        l.setPrincipalAmount(principal);
        l.setInterestRate(annualRatePct);
        l.setTenureMonths(tenureMonths);
        l.setStartDate(startDate);
        l.setEmiAmount(emi);
        l.setEmisPaid(0);
        l.setLastPaidMonth(null);
        l.setStatus(Status.ACTIVE);
        l.setNote(blankToNull(note));
        dao.insert(l);
        return l;
    }

    public void update(int userId, int loanId, String loanType, String bankName,
                       BigDecimal principal, BigDecimal annualRatePct,
                       int tenureMonths, LocalDate startDate, String note)
            throws InvalidInputException, DatabaseException {

        validate(loanType, bankName, principal, annualRatePct, tenureMonths, startDate, note);

        Loan existing = dao.findById(loanId, userId)
                .orElseThrow(() -> new InvalidInputException("No loan with id " + loanId));

        // If the schedule inputs changed, recompute EMI. Keep emis_paid intact.
        BigDecimal emi = computeEmi(principal, annualRatePct, tenureMonths);

        existing.setLoanType(loanType.trim());
        existing.setBankName(bankName.trim());
        existing.setPrincipalAmount(principal);
        existing.setInterestRate(annualRatePct);
        existing.setTenureMonths(tenureMonths);
        existing.setStartDate(startDate);
        existing.setEmiAmount(emi);
        existing.setNote(blankToNull(note));
        // Re-open if the tenure was bumped beyond paid count
        if (existing.getEmisPaid() != null && existing.getEmisPaid() < tenureMonths) {
            existing.setStatus(Status.ACTIVE);
        }

        if (!dao.update(existing)) {
            throw new DatabaseException("Update affected 0 rows for loan id=" + loanId);
        }
    }

    public void delete(int userId, int loanId) throws InvalidInputException, DatabaseException {
        if (!dao.delete(loanId, userId)) {
            throw new InvalidInputException("No loan with id " + loanId);
        }
    }

    public void payCurrentMonth(int userId, int loanId)
            throws InvalidInputException, DatabaseException {
        String ym = YearMonth.now().format(YM);
        if (!dao.markPaidForMonth(loanId, userId, ym)) {
            throw new InvalidInputException(
                    "Could not mark paid \u2014 either this month is already logged, the loan is closed, or the id is wrong.");
        }
    }

    public Optional<Loan> findById(int userId, int loanId) throws DatabaseException {
        return dao.findById(loanId, userId);
    }

    public List<Loan> list(int userId) throws DatabaseException {
        return dao.findByUser(userId);
    }

    public LoanSummary summary(int userId) throws DatabaseException {
        List<Loan> all = dao.findByUser(userId);
        long activeCount = all.stream().filter(Loan::isActive).count();
        BigDecimal outstanding = dao.totalOutstanding(userId);
        BigDecimal monthly     = dao.totalMonthlyEmi(userId);
        return new LoanSummary(all.size(), (int) activeCount, outstanding, monthly);
    }

    // ============================================================ EMI math

    /**
     * Standard amortising EMI:
     *   EMI = P * r * (1+r)^n / ((1+r)^n - 1)
     * where r = monthly interest rate (annual% / 12 / 100), n = tenure months.
     * If rate is 0, the EMI is simply P / n.
     */
    public static BigDecimal computeEmi(BigDecimal principal,
                                        BigDecimal annualRatePct,
                                        int tenureMonths) {
        if (annualRatePct == null || annualRatePct.signum() == 0) {
            return principal.divide(BigDecimal.valueOf(tenureMonths), 2, RoundingMode.HALF_UP);
        }
        // r = annual / 12 / 100
        BigDecimal r = annualRatePct
                .divide(BigDecimal.valueOf(1200), MC);
        // (1 + r)^n  using double for the exponent then back to BigDecimal
        double pow = Math.pow(1.0 + r.doubleValue(), tenureMonths);
        BigDecimal numerator   = principal.multiply(r, MC).multiply(BigDecimal.valueOf(pow), MC);
        BigDecimal denominator = BigDecimal.valueOf(pow - 1.0);
        return numerator.divide(denominator, 2, RoundingMode.HALF_UP);
    }

    // ============================================================ helpers

    private static void validate(String loanType, String bankName, BigDecimal principal,
                                 BigDecimal rate, int tenureMonths, LocalDate startDate,
                                 String note) throws InvalidInputException {
        InputValidator.requireNonBlank(loanType, "Loan type");
        InputValidator.requireNonBlank(bankName, "Bank / lender");
        if (bankName.trim().length() > 120) {
            throw new InvalidInputException("Bank / lender must be at most 120 characters");
        }
        InputValidator.requirePositiveAmount(principal);
        if (rate == null || rate.signum() < 0) {
            throw new InvalidInputException("Interest rate cannot be negative");
        }
        if (rate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new InvalidInputException("Interest rate looks unrealistic (>100%)");
        }
        if (tenureMonths <= 0 || tenureMonths > 600) {
            throw new InvalidInputException("Tenure must be between 1 and 600 months");
        }
        if (startDate == null) {
            throw new InvalidInputException("Start date is required");
        }
        if (note != null && note.length() > 500) {
            throw new InvalidInputException("Note must be at most 500 characters");
        }
    }

    private static String blankToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}

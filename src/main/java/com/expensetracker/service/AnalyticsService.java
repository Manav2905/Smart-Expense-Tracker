package com.expensetracker.service;

import com.expensetracker.dao.AnalyticsDAO;
import com.expensetracker.dao.BudgetDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Budget;
import com.expensetracker.model.BudgetStatus;
import com.expensetracker.model.CategorySpend;
import com.expensetracker.model.MonthlyReport;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;

/**
 * Reporting / analytics façade.
 *
 * Phase 3 change: building a monthly report fans the three independent
 * DAO calls (total, per-category totals, budgets) out to a background
 * ExecutorService so they run in parallel. With HikariCP we have several
 * connections available, so the wall-clock cost drops to roughly the
 * slowest single query instead of the sum of all three.
 */
public class AnalyticsService {

    private final AnalyticsDAO analyticsDAO;
    private final BudgetDAO budgetDAO;
    private final ExecutorService executor;

    public AnalyticsService(AnalyticsDAO analyticsDAO,
                            BudgetDAO budgetDAO,
                            ExecutorService executor) {
        this.analyticsDAO = analyticsDAO;
        this.budgetDAO = budgetDAO;
        this.executor = executor;
    }

    // --- single-shot helpers (still useful for callers that need just one) ---

    public BigDecimal monthlyTotal(int userId, int month, int year)
            throws DatabaseException {
        return analyticsDAO.monthlyTotal(userId, month, year);
    }

    public List<CategorySpend> categoryTotals(int userId, int month, int year)
            throws DatabaseException {
        return analyticsDAO.categoryTotalsForMonth(userId, month, year);
    }

    // --- the new parallel aggregate -----------------------------------------

    /**
     * Builds the full monthly report by running three DB queries in parallel
     * on the analytics executor and then merging the results on the calling
     * thread. The merge itself is pure CPU work so we don't fan it out.
     */
    public MonthlyReport monthlyReport(int userId, int month, int year)
            throws DatabaseException {

        CompletableFuture<BigDecimal> totalF =
                CompletableFuture.supplyAsync(
                        () -> uncheckedTotal(userId, month, year), executor);

        CompletableFuture<List<CategorySpend>> spendsF =
                CompletableFuture.supplyAsync(
                        () -> uncheckedSpends(userId, month, year), executor);

        CompletableFuture<List<Budget>> budgetsF =
                CompletableFuture.supplyAsync(
                        () -> uncheckedBudgets(userId, month, year), executor);

        try {
            // Wait for ALL three to complete, then assemble.
            CompletableFuture.allOf(totalF, spendsF, budgetsF).get();

            BigDecimal total            = totalF.get();
            List<CategorySpend> spends  = spendsF.get();
            List<Budget> budgets        = budgetsF.get();

            List<BudgetStatus> status = mergeBudgetsAndSpends(budgets, spends, total);
            return new MonthlyReport(month, year, total, spends, status);

        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new DatabaseException("Report aggregation interrupted", ie);
        } catch (ExecutionException ee) {
            throw unwrap(ee);
        }
    }

    /** Original sequential method kept available; now built on top of monthlyReport. */
    public List<BudgetStatus> budgetVsActual(int userId, int month, int year)
            throws DatabaseException {
        return monthlyReport(userId, month, year).getBudgetStatus();
    }

    // --- internals ----------------------------------------------------------

    private List<BudgetStatus> mergeBudgetsAndSpends(List<Budget> budgets,
                                                     List<CategorySpend> spends,
                                                     BigDecimal monthTotal) {
        Map<String, BigDecimal> spentByCat = new HashMap<>();
        for (CategorySpend s : spends) {
            spentByCat.put(s.getCategoryName().toLowerCase(), s.getTotal());
        }

        List<BudgetStatus> result = new ArrayList<>();
        for (Budget b : budgets) {
            if (b.getCategoryId() == null) continue;       // Overall handled below
            BigDecimal spent = spentByCat.getOrDefault(
                    b.getCategoryName().toLowerCase(), BigDecimal.ZERO);
            result.add(new BudgetStatus(b.getCategoryName(), b.getMonthlyLimit(), spent));
        }

        BigDecimal overallLimit = budgets.stream()
                .filter(b -> b.getCategoryId() == null)
                .findFirst()
                .map(Budget::getMonthlyLimit)
                .orElse(null);
        result.add(new BudgetStatus("Overall", overallLimit, monthTotal));
        return result;
    }

    // CompletableFuture.supplyAsync wants a non-throwing Supplier, so the
    // three little wrappers below convert our checked DatabaseException into
    // an unchecked CompletionException. We re-throw the original below.

    private BigDecimal uncheckedTotal(int userId, int month, int year) {
        try { return analyticsDAO.monthlyTotal(userId, month, year); }
        catch (DatabaseException e) { throw new CompletionException(e); }
    }

    private List<CategorySpend> uncheckedSpends(int userId, int month, int year) {
        try { return analyticsDAO.categoryTotalsForMonth(userId, month, year); }
        catch (DatabaseException e) { throw new CompletionException(e); }
    }

    private List<Budget> uncheckedBudgets(int userId, int month, int year) {
        try { return budgetDAO.findByMonth(userId, month, year); }
        catch (DatabaseException e) { throw new CompletionException(e); }
    }

    private DatabaseException unwrap(ExecutionException ee) {
        Throwable cause = ee.getCause();
        if (cause instanceof DatabaseException de) return de;
        if (cause instanceof CompletionException ce && ce.getCause() instanceof DatabaseException de) return de;
        return new DatabaseException("Background report task failed", cause);
    }
}

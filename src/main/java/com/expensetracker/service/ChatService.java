package com.expensetracker.service;

import com.expensetracker.dao.LedgerFilter;
import com.expensetracker.exception.ExpenseTrackerException;
import com.expensetracker.model.BudgetStatus;
import com.expensetracker.model.CategorySpend;
import com.expensetracker.model.Expense;
import com.expensetracker.model.LedgerEntry;
import com.expensetracker.model.Loan;
import com.expensetracker.model.MonthlyReport;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local rule-based assistant. Takes a free-form question and routes it
 * to the right service to build a plain-English answer using the user's
 * real data. No network calls; everything runs against our own DB.
 *
 * Intents (in evaluation order):
 *   1. help                       -> what can you do?
 *   2. budget status              -> "am i over budget", "budget left"
 *   3. category spend             -> "how much on food this month"
 *   4. top categories             -> "where is my money going"
 *   5. total spend                -> "how much did i spend (this/last month)"
 *   6. loans / EMI                -> "total emi", "outstanding loan"
 *   7. ledger                     -> "who owes me", "what do i owe"
 *   8. savings tip                -> "how can i save"
 *   9. fallback                   -> graceful "I didn't understand"
 */
public class ChatService {

    private static final Pattern P_CATEGORY =
            Pattern.compile("(?:on|for|in)\\s+([a-z][a-z &/-]{1,30})", Pattern.CASE_INSENSITIVE);

    private final ExpenseService    expenseService;
    private final AnalyticsService  analyticsService;
    private final LoanService       loanService;
    private final LedgerService     ledgerService;
    private final InvestmentService investmentService;

    public ChatService(ExpenseService expenseService,
                       AnalyticsService analyticsService,
                       LoanService loanService,
                       LedgerService ledgerService,
                       InvestmentService investmentService) {
        this.expenseService    = expenseService;
        this.analyticsService  = analyticsService;
        this.loanService       = loanService;
        this.ledgerService     = ledgerService;
        this.investmentService = investmentService;
    }

    public String answer(int userId, String rawMessage) {
        return answer(userId, rawMessage, new ChatContext());
    }

    public String answer(int userId, String rawMessage, ChatContext ctx) {
        if (ctx == null) ctx = new ChatContext();
        if (rawMessage == null || rawMessage.isBlank()) {
            return decorate(ctx, "help", help());
        }
        String low = rawMessage.trim().toLowerCase(Locale.ROOT);

        // Debug mode toggles (handled before normalisation so they're predictable).
        if (low.equals("/debug") || low.equals("toggle debug")) {
            ctx.setDebug(!ctx.isDebug());
            return "Debug mode is now " + (ctx.isDebug() ? "ON" : "OFF")
                    + ". Replies will " + (ctx.isDebug() ? "show" : "no longer show")
                    + " an [intent=...] tag.";
        }
        if (low.equals("debug on") || low.equals("/debug on"))  { ctx.setDebug(true);  return "Debug ON."; }
        if (low.equals("debug off") || low.equals("/debug off")) { ctx.setDebug(false); return "Debug OFF."; }

        // Hinglish keywords get rewritten to English equivalents, then we try to
        // graft prior conversation context onto short follow-up messages.
        String q = normalizeHinglish(low);
        q = expandFollowUp(q, ctx);

        String reply;
        try {
            reply = dispatch(userId, q, ctx);
        } catch (ExpenseTrackerException ex) {
            ctx.setLastIntent("error");
            reply = "Sorry, I couldn't read your data right now (" + ex.getMessage() + ").";
        } catch (RuntimeException ex) {
            ctx.setLastIntent("error");
            reply = "Something went wrong on my side. Try a simpler question.";
        }
        ctx.setLastQuery(q);
        return ctx.isDebug()
                ? "[intent=" + safe(ctx.getLastIntent()) + "]\n" + reply
                : reply;
    }

    /**
     * Big intent cascade. Order matters: more specific intents come first so
     * that e.g. "biggest expense" doesn't fall into "top categories" or "spend".
     */
    private String dispatch(int userId, String q, ChatContext ctx) throws ExpenseTrackerException {
        if (matchesAny(q, "help", "what can you do", "commands", "options"))
            return tag(ctx, "help", help());

        // Date / time
        if (matchesAny(q, "today's date", "todays date", "what is the date",
                "what's the date", "current date", "date today",
                "what day is it", "what time", "current time"))
            return tag(ctx, "date", dateAnswer(q));

        // Weekly digest (one-shot summary of the last 7 days)
        if (looksLikeWeeklyDigest(q))
            return tag(ctx, "weekly", weeklyDigestAnswer(userId));

        // Savings goal calculator ("save 50000 by december")
        if (looksLikeSavingsGoal(q))
            return tag(ctx, "savings-goal", savingsGoalAnswer(userId, q));

        // "How much can I afford to spend the rest of the month?"
        if (looksLikeAfford(q))
            return tag(ctx, "afford", affordAnswer(userId, q));

        // Budget status
        if (matchesAny(q, "budget", "over budget", "remaining", "left in budget"))
            return tag(ctx, "budget", budgetAnswer(userId, q));

        // Loan prepayment / what-if simulation (check BEFORE generic loan/EMI)
        if (looksLikePrepay(q)) {
            String r = prepayAnswer(userId, q);
            if (r != null) return tag(ctx, "prepay", r);
        }

        // Detailed loan health snapshot
        if (matchesAny(q, "loan summary", "loan health", "all loans", "every loan",
                "loan snapshot", "loan status", "loans overview", "loan overview"))
            return tag(ctx, "loan-health", loanHealth(userId));

        // Loans / EMI
        if (matchesAny(q, "emi", "loan", "loans", "outstanding"))
            return tag(ctx, "loan", loanAnswer(userId));

        // Ledger overdue (must come BEFORE generic ledger)
        if (matchesAny(q, "overdue", "hasn't paid", "hasnt paid", "not paid back",
                "who didn't pay", "who hasn", "haven't paid", "havent paid",
                "past due", "long pending", "long-pending", "old dues"))
            return tag(ctx, "overdue", ledgerOverdueAnswer(userId));

        // Ledger
        if (matchesAny(q, "owe me", "owes me", "owe", "lent", "borrow", "ledger", "people"))
            return tag(ctx, "ledger", ledgerAnswer(userId, q));

        // Duplicate-expense finder (before generic expense intents)
        if (looksLikeDuplicate(q))
            return tag(ctx, "duplicates", duplicatesAnswer(userId, q));

        // Best / worst single holding (more specific than the generic portfolio intent)
        if (looksLikeBestWorstHolding(q))
            return tag(ctx, "best-worst-holding", bestWorstHoldingAnswer(userId, q));

        // Investments
        if (matchesAny(q, "invest", "stock", "stocks", "portfolio", "p/l", "profit"))
            return tag(ctx, "investments", investmentAnswer(userId));

        // Biggest single expense (more specific than top categories below)
        if (matchesAny(q, "biggest expense", "largest expense", "highest expense",
                "biggest single", "largest single", "max expense", "most expensive"))
            return tag(ctx, "biggest", biggestExpenseAnswer(userId, q));

        // Top categories
        if (matchesAny(q, "top categor", "where is my money", "where does my money",
                "biggest category", "most spent"))
            return tag(ctx, "top-categories", topCategoriesAnswer(userId, q));

        // Full itemised list of expenses
        if (matchesAny(q, "list expense", "list expenses", "list my expense",
                "each expense", "each expenses", "all expenses", "all my expenses",
                "every expense", "show expense", "show expenses",
                "itemise", "itemize", "itemised", "itemized",
                "transaction", "transactions"))
            return tag(ctx, "list", listExpensesAnswer(userId, q));

        // Full month breakdown
        if (matchesAny(q,
                "entire detail", "full detail", "complete detail", "all detail",
                "breakdown", "break down", "summary", "overview",
                "detail of my spending", "details of my spending",
                "detail of my expense", "details of my expense"))
            return tag(ctx, "breakdown", breakdownAnswer(userId, q));

        // Forecast / prediction
        if (looksLikeForecast(q))
            return tag(ctx, "forecast", forecastAnswer(userId, q));

        // Recent activity
        if (looksLikeRecent(q))
            return tag(ctx, "recent", recentActivityAnswer(userId, q));

        // Month-over-month comparison
        if (looksLikeCompare(q))
            return tag(ctx, "compare", compareMonthsAnswer(userId, q));

        // Average per day / per week
        if (looksLikeAverage(q))
            return tag(ctx, "average", averageSpendAnswer(userId, q));

        // Recurring / subscriptions
        if (matchesAny(q, "subscription", "subscriptions", "recurring",
                "monthly fixed", "fixed costs", "regular payment", "regular payments"))
            return tag(ctx, "recurring", recurringAnswer(userId));

        // Category-specific or total spend
        if (matchesAny(q, "spend", "spent", "spending", "how much"))
            return tag(ctx, "spend", spendAnswer(userId, q));

        // Savings tip
        if (matchesAny(q, "save more", "how can i save", "saving", "tip", "advice"))
            return tag(ctx, "savings-tip", savingsTip(userId));

        return tag(ctx, "fallback", fallback());
    }

    /** Set the matched intent on the context and return the reply unchanged. */
    private static String tag(ChatContext ctx, String intent, String reply) {
        ctx.setLastIntent(intent);
        return reply;
    }

    /** Tag + apply the debug prefix in one shot (used for the few early returns). */
    private static String decorate(ChatContext ctx, String intent, String reply) {
        ctx.setLastIntent(intent);
        return ctx.isDebug() ? "[intent=" + intent + "]\n" + reply : reply;
    }

    // -------------------------------------------------------------- answers

    private String help() {
        return "I can answer things like:\n" +
                "  \u2022 How much did I spend this month?\n" +
                "  \u2022 Predict my spending for this month.\n" +
                "  \u2022 How much can I afford for the rest of the month?\n" +
                "  \u2022 Compare this month vs last month.\n" +
                "  \u2022 What\u2019s my biggest expense this month?\n" +
                "  \u2022 What\u2019s my average daily / weekly spend?\n" +
                "  \u2022 What did I spend yesterday / in the last 7 days?\n" +
                "  \u2022 Show my recurring / subscription expenses.\n" +
                "  \u2022 Full breakdown of this month.\n" +
                "  \u2022 List all my expenses this month.\n" +
                "  \u2022 How much on food in May?\n" +
                "  \u2022 Am I over budget?\n" +
                "  \u2022 Loan summary / what is my total EMI?\n" +
                "  \u2022 If I prepay 200000 on education loan, what happens?\n" +
                "  \u2022 Who owes me money? Who is overdue?\n" +
                "  \u2022 How is my investment portfolio doing?\n" +
                "  \u2022 How can I save more?";
    }

    private String fallback() {
        return "I didn't quite get that. Try asking about your spending, budget, " +
                "loans, people who owe you, or investments. Type \"help\" to see examples.";
    }

    private String dateAnswer(String q) {
        LocalDate today = LocalDate.now();
        String prettyDate = today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy"));
        if (matchesAny(q, "time")) {
            String prettyTime = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a"));
            return "It's " + prettyTime + " on " + prettyDate + ".";
        }
        return "Today is " + prettyDate + ".";
    }

    private static boolean looksLikeForecast(String q) {
        boolean hasForecastWord = q.contains("predict") || q.contains("forecast")
                || q.contains("projection") || q.contains("projected") || q.contains("project")
                || q.contains("estimate") || q.contains("estimated")
                || q.contains("expected") || q.contains("will spend") || q.contains("end up spending")
                || q.contains("on track") || q.contains("pace") || q.contains("trend")
                || (q.contains("how much") && (q.contains("will") || q.contains("by month end") || q.contains("by end of month")));
        boolean hasMonthScope = q.contains("month") || q.contains("this month")
                || q.contains("entire month") || q.contains("whole month")
                || q.contains("by month end") || q.contains("by end of month")
                || q.contains("rest of") || q.contains("remaining");
        return hasForecastWord && hasMonthScope;
    }

    private String forecastAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth ym = parseMonth(q);
        LocalDate today = LocalDate.now();
        YearMonth currentYm = YearMonth.from(today);

        // We can only project for current or future months. Past months: report the actual.
        if (ym.isBefore(currentYm)) {
            BigDecimal total = analyticsService.monthlyTotal(userId, ym.getMonthValue(), ym.getYear());
            return humanMonth(ym) + " is already complete. Total spend was \u20B9" + money(total) + ".";
        }

        int daysInMonth = ym.lengthOfMonth();
        BigDecimal spentSoFar;
        int daysElapsed;

        if (ym.equals(currentYm)) {
            spentSoFar = analyticsService.monthlyTotal(userId, ym.getMonthValue(), ym.getYear());
            daysElapsed = today.getDayOfMonth();
        } else {
            // Future month: base projection on a recent average instead.
            spentSoFar = BigDecimal.ZERO;
            daysElapsed = 0;
        }

        BigDecimal projection;
        String basis;

        if (daysElapsed >= 3) {
            // Pace-based projection: (spent / daysElapsed) * daysInMonth
            BigDecimal dailyAvg = spentSoFar.divide(BigDecimal.valueOf(daysElapsed), 4, RoundingMode.HALF_UP);
            projection = dailyAvg.multiply(BigDecimal.valueOf(daysInMonth)).setScale(2, RoundingMode.HALF_UP);
            basis = "based on \u20B9" + money(spentSoFar) + " spent in the first " + daysElapsed
                    + " day" + (daysElapsed == 1 ? "" : "s") + " (avg \u20B9" + money(dailyAvg) + "/day)";
        } else {
            // Too early in the month — average the last 3 completed months.
            BigDecimal sum = BigDecimal.ZERO;
            int counted = 0;
            for (int i = 1; i <= 3; i++) {
                YearMonth past = currentYm.minusMonths(i);
                BigDecimal t = analyticsService.monthlyTotal(userId, past.getMonthValue(), past.getYear());
                if (t != null && t.signum() > 0) {
                    sum = sum.add(t);
                    counted++;
                }
            }
            if (counted == 0) {
                return "Not enough history yet to predict " + humanMonth(ym)
                        + ". Log a few more expenses and ask again.";
            }
            projection = sum.divide(BigDecimal.valueOf(counted), 2, RoundingMode.HALF_UP);
            basis = "based on the average of your last " + counted + " month"
                    + (counted == 1 ? "" : "s");
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Projected spend for ").append(humanMonth(ym))
          .append(": \u20B9").append(money(projection)).append(".\n");
        sb.append("  \u2022 ").append(basis).append(".\n");
        if (ym.equals(currentYm) && daysElapsed > 0 && daysElapsed < daysInMonth) {
            BigDecimal remainingDays = BigDecimal.valueOf(daysInMonth - daysElapsed);
            BigDecimal remaining = projection.subtract(spentSoFar).max(BigDecimal.ZERO);
            BigDecimal perDay = remainingDays.signum() == 0 ? BigDecimal.ZERO
                    : remaining.divide(remainingDays, 2, RoundingMode.HALF_UP);
            sb.append("  \u2022 You\u2019ve spent \u20B9").append(money(spentSoFar))
              .append(" of that so far; about \u20B9").append(money(remaining))
              .append(" likely over the remaining ").append(remainingDays).append(" days (\u20B9")
              .append(money(perDay)).append("/day).\n");
        }
        sb.append("Note: this is a simple straight-line estimate, not a guarantee.");
        return sb.toString();
    }

    private String spendAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth ym = parseMonth(q);
        String category = parseCategory(q);

        if (category != null) {
            BigDecimal sum = sumExpenses(userId, ym, category);
            String label = humanMonth(ym);
            if (sum.signum() > 0) {
                return "You spent \u20B9" + money(sum) + " on \"" + category + "\" in " + label + ".";
            }
            // No category match — try a merchant / description search before giving up.
            BigDecimal viaDesc = sumExpensesByDescription(userId, ym, category);
            if (viaDesc.signum() > 0) {
                return "No category called \"" + category + "\", but I found \u20B9"
                        + money(viaDesc) + " of expenses mentioning \"" + category
                        + "\" in " + label + ".";
            }
            String hint = categorySuggestion(userId, ym, category);
            return "No spending on \"" + category + "\" in " + label + "."
                    + (hint == null ? "" : " " + hint);
        }

        BigDecimal total = analyticsService.monthlyTotal(userId, ym.getMonthValue(), ym.getYear());
        return "Your total spending in " + humanMonth(ym) + " is \u20B9" + money(total) + ".";
    }

    private String topCategoriesAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth ym = parseMonth(q);
        List<CategorySpend> cats = new ArrayList<>(
                analyticsService.categoryTotals(userId, ym.getMonthValue(), ym.getYear()));
        if (cats.isEmpty()) {
            return "No expenses recorded in " + humanMonth(ym) + " yet.";
        }
        cats.sort(Comparator.comparing(CategorySpend::getTotal).reversed());

        StringBuilder sb = new StringBuilder("Top categories in ")
                .append(humanMonth(ym)).append(":\n");
        int n = Math.min(5, cats.size());
        for (int i = 0; i < n; i++) {
            CategorySpend c = cats.get(i);
            sb.append("  ").append(i + 1).append(". ")
              .append(c.getCategoryName()).append(" \u2014 \u20B9")
              .append(money(c.getTotal())).append('\n');
        }
        return sb.toString().trim();
    }

    private String budgetAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth ym = parseMonth(q);
        MonthlyReport rep = analyticsService.monthlyReport(
                userId, ym.getMonthValue(), ym.getYear());
        List<BudgetStatus> all = rep.getBudgetStatus();
        if (all == null || all.isEmpty()) {
            return "You haven't set any budgets for " + humanMonth(ym) + ".";
        }
        StringBuilder sb = new StringBuilder("Budget status for ")
                .append(humanMonth(ym)).append(":\n");
        for (BudgetStatus b : all) {
            if (b.getLimit() == null) continue;
            String tag = b.isOverBudget() ? "OVER" : "ok";
            sb.append("  \u2022 ").append(b.getCategoryName()).append(" \u2014 \u20B9")
              .append(money(b.getSpent())).append(" / \u20B9")
              .append(money(b.getLimit()))
              .append(" (").append(tag).append(")\n");
        }
        String txt = sb.toString().trim();
        return txt.isEmpty() ? "No category budgets set for " + humanMonth(ym) + "." : txt;
    }

    private String loanAnswer(int userId) throws ExpenseTrackerException {
        LoanSummary s = loanService.summary(userId);
        if (s.getTotalLoans() == 0) {
            return "You have no loans recorded.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(s.getActiveLoans()).append(" active loan(s) of ")
          .append(s.getTotalLoans()).append(" total. ")
          .append("Total outstanding: \u20B9").append(money(s.getTotalOutstanding()))
          .append(". Monthly EMI burden: \u20B9").append(money(s.getMonthlyEmiBurden())).append(".");
        List<Loan> loans = loanService.list(userId);
        if (!loans.isEmpty()) {
            sb.append('\n');
            for (Loan l : loans) {
                if (!l.isActive()) continue;
                sb.append("  \u2022 ").append(l.getBankName())
                  .append(" (").append(l.getLoanType()).append(") \u2014 EMI \u20B9")
                  .append(money(l.getEmiAmount())).append('\n');
            }
        }
        return sb.toString().trim();
    }

    private String ledgerAnswer(int userId, String q) throws ExpenseTrackerException {
        LedgerSummary sum = ledgerService.summary(userId);
        StringBuilder sb = new StringBuilder();
        sb.append("People owe you: \u20B9").append(money(sum.getReceivableTotal())).append(".\n");
        sb.append("You owe others: \u20B9").append(money(sum.getPayableTotal())).append(".\n");
        BigDecimal net = sum.getNetBalance();
        if (net.signum() > 0) {
            sb.append("Net: you're up by \u20B9").append(money(net)).append('.');
        } else if (net.signum() < 0) {
            sb.append("Net: you owe \u20B9").append(money(net.abs())).append(" overall.");
        } else {
            sb.append("Net: even.");
        }
        return sb.toString();
    }

    private String investmentAnswer(int userId) throws ExpenseTrackerException {
        List<InvestmentView> views = investmentService.list(userId);
        if (views.isEmpty()) {
            return "You haven't recorded any investments yet.";
        }
        InvestmentSummary sum = investmentService.summary(views);
        StringBuilder sb = new StringBuilder();
        sb.append(sum.getHoldings()).append(" holding(s). ")
          .append("Invested: \u20B9").append(money(sum.getInvested()))
          .append(". Current value: \u20B9").append(money(sum.getCurrentValue())).append(".\n");
        BigDecimal pl = sum.getProfitLoss();
        if (pl.signum() >= 0) {
            sb.append("Net gain: \u20B9").append(money(pl))
              .append(" (").append(money(sum.getProfitLossPercent())).append("%).");
        } else {
            sb.append("Net loss: \u20B9").append(money(pl.abs()))
              .append(" (").append(money(sum.getProfitLossPercent())).append("%).");
        }
        return sb.toString();
    }

    // ------------------------------------------------ list / breakdown intents

    /** Print every expense for the chosen month, oldest first, capped at 25 rows. */
    private String listExpensesAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth ym = parseMonth(q);
        String category = parseCategory(q);
        List<Expense> rows = expenseService.listExpensesBetween(
                userId, ym.atDay(1), ym.atEndOfMonth());

        if (category != null) {
            List<Expense> filtered = new ArrayList<>();
            String want = category.toLowerCase(Locale.ROOT);
            for (Expense e : rows) {
                String name = e.getCategoryName();
                if (name != null && name.toLowerCase(Locale.ROOT).contains(want)) {
                    filtered.add(e);
                }
            }
            rows = filtered;
        }

        if (rows.isEmpty()) {
            return "No expenses recorded for " + humanMonth(ym)
                    + (category == null ? "." : " in \"" + category + "\".");
        }

        rows.sort(Comparator.comparing(Expense::getExpenseDate));

        BigDecimal total = BigDecimal.ZERO;
        for (Expense e : rows) total = total.add(e.getAmount());

        int cap = 25;
        StringBuilder sb = new StringBuilder();
        sb.append("Expenses in ").append(humanMonth(ym));
        if (category != null) sb.append(" (\"").append(category).append("\")");
        sb.append(" \u2014 ").append(rows.size()).append(" item(s), total \u20B9")
          .append(money(total)).append(":\n");

        int shown = Math.min(rows.size(), cap);
        for (int i = 0; i < shown; i++) {
            Expense e = rows.get(i);
            sb.append("  \u2022 ").append(e.getExpenseDate()).append("  \u20B9")
              .append(money(e.getAmount())).append("  ")
              .append(safe(e.getCategoryName()));
            String desc = e.getDescription();
            if (desc != null && !desc.isBlank()) {
                sb.append("  \u2014 ").append(desc.trim());
            }
            sb.append('\n');
        }
        if (rows.size() > cap) {
            sb.append("  \u2026 and ").append(rows.size() - cap)
              .append(" more. Open the Expenses page for the full list.");
        }
        return sb.toString().trim();
    }

    /** Combined month overview: total, category breakdown, and the 5 most recent items. */
    private String breakdownAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth ym = parseMonth(q);
        BigDecimal total = analyticsService.monthlyTotal(
                userId, ym.getMonthValue(), ym.getYear());
        List<CategorySpend> cats = new ArrayList<>(
                analyticsService.categoryTotals(userId, ym.getMonthValue(), ym.getYear()));

        if ((cats == null || cats.isEmpty()) && total.signum() == 0) {
            return "No spending recorded for " + humanMonth(ym) + " yet.";
        }
        cats.sort(Comparator.comparing(CategorySpend::getTotal).reversed());

        StringBuilder sb = new StringBuilder();
        sb.append("Full breakdown for ").append(humanMonth(ym)).append(":\n");
        sb.append("  Total spent: \u20B9").append(money(total)).append('\n');

        sb.append("\nBy category:\n");
        for (CategorySpend c : cats) {
            sb.append("  \u2022 ").append(c.getCategoryName())
              .append(" \u2014 \u20B9").append(money(c.getTotal()));
            if (total.signum() > 0) {
                BigDecimal pct = c.getTotal()
                        .multiply(BigDecimal.valueOf(100))
                        .divide(total, 1, RoundingMode.HALF_UP);
                sb.append(" (").append(pct.toPlainString()).append("%)");
            }
            sb.append('\n');
        }

        List<Expense> rows = expenseService.listExpensesBetween(
                userId, ym.atDay(1), ym.atEndOfMonth());
        if (!rows.isEmpty()) {
            rows.sort(Comparator.comparing(Expense::getExpenseDate).reversed());
            int shown = Math.min(5, rows.size());
            sb.append("\nMost recent:\n");
            for (int i = 0; i < shown; i++) {
                Expense e = rows.get(i);
                sb.append("  \u2022 ").append(e.getExpenseDate()).append("  \u20B9")
                  .append(money(e.getAmount())).append("  ")
                  .append(safe(e.getCategoryName()));
                String desc = e.getDescription();
                if (desc != null && !desc.isBlank()) {
                    sb.append("  \u2014 ").append(desc.trim());
                }
                sb.append('\n');
            }
            if (rows.size() > shown) {
                sb.append("Ask \"list all expenses this month\" to see every item.");
            }
        }
        return sb.toString().trim();
    }

    private static String safe(String s) { return s == null ? "" : s; }

    // ====================================================================
    // ============== NEW FEATURE INTENTS (added in this batch) ===========
    // ====================================================================

    // ----- Afford / rest-of-month -----

    private static boolean looksLikeAfford(String q) {
        boolean money  = q.contains("afford") || q.contains("can i spend") || q.contains("safe to spend")
                || q.contains("how much left") || q.contains("how much can i")
                || q.contains("how much remaining") || q.contains("budget left")
                || q.contains("spare");
        boolean scope = q.contains("rest of") || q.contains("remaining") || q.contains("left")
                || q.contains("month") || q.contains("week");
        return money && scope;
    }

    private String affordAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth ym = YearMonth.now();
        LocalDate today = LocalDate.now();
        int daysInMonth = ym.lengthOfMonth();
        int daysLeft = Math.max(0, daysInMonth - today.getDayOfMonth());
        BigDecimal spent = analyticsService.monthlyTotal(userId, ym.getMonthValue(), ym.getYear());

        // Budget cap = sum of category budgets if set, else fallback to 3-month average spend.
        MonthlyReport rep = analyticsService.monthlyReport(userId, ym.getMonthValue(), ym.getYear());
        BigDecimal cap = BigDecimal.ZERO;
        boolean fromBudget = false;
        if (rep != null && rep.getBudgetStatus() != null) {
            for (BudgetStatus b : rep.getBudgetStatus()) {
                if (b.getLimit() != null) {
                    cap = cap.add(b.getLimit());
                    fromBudget = true;
                }
            }
        }
        if (!fromBudget) cap = averageOfLastMonths(userId, 3);

        if (cap.signum() <= 0) {
            return "I don't have a budget or enough history to estimate that. Set monthly budgets or log a couple more months of expenses.";
        }

        BigDecimal remainingBudget = cap.subtract(spent);
        StringBuilder sb = new StringBuilder();
        sb.append("Affordability for the rest of ").append(humanMonth(ym)).append(":\n");
        sb.append("  \u2022 ").append(fromBudget ? "Total budget" : "Estimated cap (avg of last months)")
          .append(": \u20B9").append(money(cap)).append('\n');
        sb.append("  \u2022 Spent so far: \u20B9").append(money(spent)).append('\n');
        if (remainingBudget.signum() <= 0) {
            sb.append("  \u2022 You're already \u20B9").append(money(remainingBudget.abs()))
              .append(" over. Ideally don't spend anything more this month.");
            return sb.toString();
        }
        sb.append("  \u2022 Remaining: \u20B9").append(money(remainingBudget)).append('\n');
        if (daysLeft > 0) {
            BigDecimal perDay = remainingBudget.divide(BigDecimal.valueOf(daysLeft), 2, RoundingMode.HALF_UP);
            sb.append("  \u2022 That's \u20B9").append(money(perDay))
              .append("/day across the next ").append(daysLeft).append(" day")
              .append(daysLeft == 1 ? "" : "s").append(".");
        } else {
            sb.append("  \u2022 The month is over today.");
        }
        return sb.toString();
    }

    private BigDecimal averageOfLastMonths(int userId, int n) throws ExpenseTrackerException {
        YearMonth ym = YearMonth.now();
        BigDecimal sum = BigDecimal.ZERO;
        int counted = 0;
        for (int i = 1; i <= n; i++) {
            YearMonth past = ym.minusMonths(i);
            BigDecimal t = analyticsService.monthlyTotal(userId, past.getMonthValue(), past.getYear());
            if (t != null && t.signum() > 0) { sum = sum.add(t); counted++; }
        }
        return counted == 0 ? BigDecimal.ZERO
                : sum.divide(BigDecimal.valueOf(counted), 2, RoundingMode.HALF_UP);
    }

    // ----- Recent activity -----

    private static boolean looksLikeRecent(String q) {
        return q.contains("today") || q.contains("yesterday")
                || q.contains("last 7 days") || q.contains("last seven days")
                || q.contains("this week") || q.contains("past week") || q.contains("last week")
                || q.matches(".*last\\s+\\d+\\s+day.*");
    }

    private String recentActivityAnswer(int userId, String q) throws ExpenseTrackerException {
        LocalDate today = LocalDate.now();
        LocalDate from;
        LocalDate to = today;
        String label;

        if (q.contains("yesterday")) {
            from = today.minusDays(1); to = today.minusDays(1); label = "yesterday";
        } else if (q.contains("today")) {
            from = today; label = "today";
        } else if (q.contains("last week")) {
            // Monday-Sunday of the previous calendar week
            LocalDate thisMonday = today.minusDays((today.getDayOfWeek().getValue() + 6) % 7);
            from = thisMonday.minusDays(7); to = thisMonday.minusDays(1);
            label = "last week";
        } else if (q.contains("this week") || q.contains("past week")) {
            from = today.minusDays(6); label = "the past 7 days";
        } else {
            int n = 7;
            Matcher m = Pattern.compile("last\\s+(\\d+)\\s+day").matcher(q);
            if (m.find()) { try { n = Math.max(1, Math.min(60, Integer.parseInt(m.group(1)))); } catch (Exception ignore) {} }
            from = today.minusDays(n - 1L); label = "the last " + n + " days";
        }

        List<Expense> rows = expenseService.listExpensesBetween(userId, from, to);
        if (rows.isEmpty()) return "No expenses recorded for " + label + ".";

        BigDecimal total = BigDecimal.ZERO;
        for (Expense e : rows) total = total.add(e.getAmount());
        rows.sort(Comparator.comparing(Expense::getExpenseDate).reversed());

        StringBuilder sb = new StringBuilder();
        sb.append("You spent \u20B9").append(money(total)).append(" across ")
          .append(rows.size()).append(" expense(s) in ").append(label).append(":\n");
        int cap = 15;
        for (int i = 0; i < Math.min(rows.size(), cap); i++) {
            Expense e = rows.get(i);
            sb.append("  \u2022 ").append(e.getExpenseDate()).append("  \u20B9")
              .append(money(e.getAmount())).append("  ").append(safe(e.getCategoryName()));
            if (e.getDescription() != null && !e.getDescription().isBlank()) {
                sb.append("  \u2014 ").append(e.getDescription().trim());
            }
            sb.append('\n');
        }
        if (rows.size() > cap) {
            sb.append("  \u2026 and ").append(rows.size() - cap).append(" more.");
        }
        return sb.toString().trim();
    }

    // ----- Month-over-month compare -----

    private static boolean looksLikeCompare(String q) {
        if (q.contains("compare") && q.contains("month")) return true;
        if ((q.contains("vs") || q.contains("versus")) && q.contains("month")) return true;
        if ((q.contains("more than") || q.contains("less than")) && q.contains("last month")) return true;
        if (q.contains("month over month") || q.contains("month-over-month")) return true;
        return false;
    }

    private String compareMonthsAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth now = YearMonth.now();
        YearMonth prev = now.minusMonths(1);
        BigDecimal nowTotal  = analyticsService.monthlyTotal(userId, now.getMonthValue(),  now.getYear());
        BigDecimal prevTotal = analyticsService.monthlyTotal(userId, prev.getMonthValue(), prev.getYear());

        Map<String, BigDecimal> nowCat  = catMap(analyticsService.categoryTotals(userId, now.getMonthValue(),  now.getYear()));
        Map<String, BigDecimal> prevCat = catMap(analyticsService.categoryTotals(userId, prev.getMonthValue(), prev.getYear()));
        Map<String, BigDecimal> allCats = new LinkedHashMap<>();
        for (String k : nowCat.keySet())  allCats.put(k, BigDecimal.ZERO);
        for (String k : prevCat.keySet()) allCats.putIfAbsent(k, BigDecimal.ZERO);

        StringBuilder sb = new StringBuilder();
        sb.append(humanMonth(now)).append(" vs ").append(humanMonth(prev)).append(":\n");
        sb.append("  \u2022 Total: \u20B9").append(money(nowTotal)).append(" vs \u20B9")
          .append(money(prevTotal)).append("  ").append(deltaTag(nowTotal, prevTotal)).append('\n');

        if (!allCats.isEmpty()) {
            // Sort categories by absolute change, descending
            List<String> keys = new ArrayList<>(allCats.keySet());
            keys.sort((a, b) -> nowCat.getOrDefault(b, BigDecimal.ZERO)
                    .subtract(prevCat.getOrDefault(b, BigDecimal.ZERO)).abs()
                    .compareTo(nowCat.getOrDefault(a, BigDecimal.ZERO)
                            .subtract(prevCat.getOrDefault(a, BigDecimal.ZERO)).abs()));
            sb.append("\nBiggest movers:\n");
            int shown = 0;
            for (String k : keys) {
                if (shown == 6) break;
                BigDecimal a = nowCat.getOrDefault(k, BigDecimal.ZERO);
                BigDecimal b = prevCat.getOrDefault(k, BigDecimal.ZERO);
                if (a.signum() == 0 && b.signum() == 0) continue;
                sb.append("  \u2022 ").append(k).append(": \u20B9").append(money(a))
                  .append(" vs \u20B9").append(money(b)).append("  ").append(deltaTag(a, b)).append('\n');
                shown++;
            }
        }
        return sb.toString().trim();
    }

    private static Map<String, BigDecimal> catMap(List<CategorySpend> in) {
        Map<String, BigDecimal> m = new LinkedHashMap<>();
        if (in == null) return m;
        for (CategorySpend c : in) m.merge(c.getCategoryName(), c.getTotal(), BigDecimal::add);
        return m;
    }

    private static String deltaTag(BigDecimal a, BigDecimal b) {
        BigDecimal diff = a.subtract(b);
        if (b.signum() == 0) {
            if (a.signum() == 0) return "(unchanged)";
            return "(new spending of \u20B9" + money(a) + ")";
        }
        BigDecimal pct = diff.multiply(BigDecimal.valueOf(100))
                .divide(b.abs(), 1, RoundingMode.HALF_UP);
        String arrow = diff.signum() > 0 ? "\u25B2" : (diff.signum() < 0 ? "\u25BC" : "=");
        return "(" + arrow + " \u20B9" + money(diff.abs()) + " / "
                + pct.abs().toPlainString() + "%)";
    }

    // ----- Biggest single expense -----

    private String biggestExpenseAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth ym = parseMonth(q);
        String category = parseCategory(q);
        List<Expense> rows = expenseService.listExpensesBetween(
                userId, ym.atDay(1), ym.atEndOfMonth());
        if (category != null) {
            String want = category.toLowerCase(Locale.ROOT);
            List<Expense> filtered = new ArrayList<>();
            for (Expense e : rows) {
                if (e.getCategoryName() != null
                        && e.getCategoryName().toLowerCase(Locale.ROOT).contains(want)) {
                    filtered.add(e);
                }
            }
            rows = filtered;
        }
        if (rows.isEmpty()) {
            return "No expenses found for " + humanMonth(ym)
                    + (category == null ? "." : " in \"" + category + "\".");
        }
        rows.sort(Comparator.comparing(Expense::getAmount).reversed());
        Expense top = rows.get(0);
        StringBuilder sb = new StringBuilder();
        sb.append("Biggest expense in ").append(humanMonth(ym));
        if (category != null) sb.append(" (").append(category).append(")");
        sb.append(": \u20B9").append(money(top.getAmount()))
          .append(" on ").append(top.getExpenseDate())
          .append(" \u2014 ").append(safe(top.getCategoryName()));
        if (top.getDescription() != null && !top.getDescription().isBlank()) {
            sb.append(" (").append(top.getDescription().trim()).append(")");
        }
        if (rows.size() >= 3) {
            sb.append("\n\nRunners-up:\n");
            for (int i = 1; i < Math.min(rows.size(), 4); i++) {
                Expense e = rows.get(i);
                sb.append("  ").append(i + 1).append(". \u20B9")
                  .append(money(e.getAmount())).append("  ")
                  .append(safe(e.getCategoryName())).append(" \u2014 ").append(e.getExpenseDate()).append('\n');
            }
        }
        return sb.toString().trim();
    }

    // ----- Average per day / per week -----

    private static boolean looksLikeAverage(String q) {
        if (!(q.contains("average") || q.contains("avg") || q.contains("per day") || q.contains("per week")
                || q.contains("each day") || q.contains("each week") || q.contains("daily") || q.contains("weekly"))) {
            return false;
        }
        return q.contains("spend") || q.contains("spent") || q.contains("spending")
                || q.contains("day") || q.contains("week");
    }

    private String averageSpendAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth ym = parseMonth(q);
        String category = parseCategory(q);
        boolean weekly = q.contains("week") || q.contains("weekly");
        BigDecimal total;
        if (category != null) total = sumExpenses(userId, ym, category);
        else total = analyticsService.monthlyTotal(userId, ym.getMonthValue(), ym.getYear());

        LocalDate today = LocalDate.now();
        int days;
        if (ym.equals(YearMonth.now())) days = today.getDayOfMonth();
        else days = ym.lengthOfMonth();
        if (days <= 0) days = 1;

        BigDecimal perDay  = total.divide(BigDecimal.valueOf(days), 2, RoundingMode.HALF_UP);
        BigDecimal perWeek = perDay.multiply(BigDecimal.valueOf(7)).setScale(2, RoundingMode.HALF_UP);

        StringBuilder sb = new StringBuilder();
        sb.append("Average ").append(weekly ? "weekly" : "daily").append(" spend");
        if (category != null) sb.append(" on ").append(category);
        sb.append(" in ").append(humanMonth(ym)).append(": \u20B9")
          .append(money(weekly ? perWeek : perDay)).append('.');
        sb.append("\n  \u2022 Total \u20B9").append(money(total)).append(" over ")
          .append(days).append(" day(s).");
        if (weekly) sb.append("\n  \u2022 That's \u20B9").append(money(perDay)).append("/day on average.");
        else sb.append("\n  \u2022 That's \u20B9").append(money(perWeek)).append("/week.");
        return sb.toString();
    }

    // ----- Recurring / subscription detection -----

    private String recurringAnswer(int userId) throws ExpenseTrackerException {
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusMonths(3);
        List<Expense> rows = expenseService.listExpensesBetween(userId, from, today);
        if (rows.isEmpty()) return "Not enough history to spot recurring expenses yet.";

        // Group by (categoryName + amount rounded). Anything appearing in 2 of the last 3 months
        // (or 3 different calendar months) at a similar amount is treated as recurring.
        Map<String, List<Expense>> groups = new HashMap<>();
        for (Expense e : rows) {
            String key = safe(e.getCategoryName()).toLowerCase(Locale.ROOT)
                    + "|" + e.getAmount().setScale(0, RoundingMode.HALF_UP).toPlainString();
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(e);
        }

        List<String> recurring = new ArrayList<>();
        BigDecimal monthlyTotal = BigDecimal.ZERO;
        Map<String, BigDecimal> dedupAmount = new LinkedHashMap<>();
        for (Map.Entry<String, List<Expense>> g : groups.entrySet()) {
            List<Expense> list = g.getValue();
            if (list.size() < 2) continue;
            // Count distinct calendar months
            java.util.Set<YearMonth> months = new java.util.HashSet<>();
            for (Expense e : list) months.add(YearMonth.from(e.getExpenseDate()));
            if (months.size() < 2) continue;
            Expense sample = list.get(0);
            String label = safe(sample.getCategoryName()) + " \u2014 \u20B9" + money(sample.getAmount());
            String descAny = null;
            for (Expense e : list) {
                if (e.getDescription() != null && !e.getDescription().isBlank()) {
                    descAny = e.getDescription().trim(); break;
                }
            }
            if (descAny != null) label += "  (" + descAny + ")";
            label += "  \u00d7" + months.size() + " months";
            recurring.add(label);
            dedupAmount.put(g.getKey(), sample.getAmount());
        }
        for (BigDecimal v : dedupAmount.values()) monthlyTotal = monthlyTotal.add(v);

        if (recurring.isEmpty()) return "I couldn't find any clearly recurring expenses in the last 3 months.";
        StringBuilder sb = new StringBuilder("Likely recurring expenses (last 3 months):\n");
        for (String r : recurring) sb.append("  \u2022 ").append(r).append('\n');
        sb.append("Estimated fixed monthly outflow: \u20B9").append(money(monthlyTotal)).append(".");
        return sb.toString();
    }

    // ----- Loan health (richer than loanAnswer) -----

    private String loanHealth(int userId) throws ExpenseTrackerException {
        List<Loan> loans = loanService.list(userId);
        if (loans == null || loans.isEmpty()) return "You have no loans recorded.";
        StringBuilder sb = new StringBuilder("Loan health snapshot:\n");
        for (Loan l : loans) {
            if (!l.isActive()) continue;
            BigDecimal annual = l.getInterestRate();
            int paid    = l.getEmisPaid()     == null ? 0 : l.getEmisPaid();
            int tenure  = l.getTenureMonths() == null ? 0 : l.getTenureMonths();
            int rem     = Math.max(0, tenure - paid);
            BigDecimal r = annual == null ? BigDecimal.ZERO
                    : annual.divide(BigDecimal.valueOf(1200), 10, RoundingMode.HALF_UP);
            BigDecimal outstanding = (l.getEmiAmount() == null || rem == 0)
                    ? BigDecimal.ZERO : outstandingPrincipal(l, r, rem);
            BigDecimal totalLeft = l.getEmiAmount() == null ? BigDecimal.ZERO
                    : l.getEmiAmount().multiply(BigDecimal.valueOf(rem));
            BigDecimal interestLeft = totalLeft.subtract(outstanding).max(BigDecimal.ZERO);

            sb.append("  \u2022 ").append(l.getLoanType()).append(" / ").append(l.getBankName())
              .append('\n');
            sb.append("      EMI \u20B9").append(money(l.getEmiAmount()))
              .append("   Rate ").append(annual == null ? "-" : annual.toPlainString()).append("%")
              .append("   Paid ").append(paid).append("/").append(tenure)
              .append("   Progress ").append(l.getProgressPercent()).append("%\n");
            sb.append("      Outstanding \u20B9").append(money(outstanding))
              .append("   Interest left \u20B9").append(money(interestLeft))
              .append("   Months left ").append(rem).append('\n');
        }
        return sb.toString().trim();
    }

    // ----- Ledger overdue -----

    private String ledgerOverdueAnswer(int userId) throws ExpenseTrackerException {
        List<LedgerEntry> all = ledgerService.list(userId, new LedgerFilter());
        if (all == null || all.isEmpty()) return "You haven't recorded any ledger entries.";
        LocalDate today = LocalDate.now();
        List<LedgerEntry> overdue = new ArrayList<>();
        for (LedgerEntry e : all) {
            if (e.isSettled()) continue;
            LocalDate ref = e.getDueDate() != null ? e.getDueDate() : e.getTxnDate();
            if (ref == null) continue;
            long days = ChronoUnit.DAYS.between(ref, today);
            if (e.getDueDate() != null ? days > 0 : days > 30) overdue.add(e);
        }
        if (overdue.isEmpty()) return "No overdue entries. Everyone is on time.";
        // Sort: most overdue first
        overdue.sort((a, b) -> {
            LocalDate ra = a.getDueDate() != null ? a.getDueDate() : a.getTxnDate();
            LocalDate rb = b.getDueDate() != null ? b.getDueDate() : b.getTxnDate();
            return ra.compareTo(rb);
        });
        StringBuilder sb = new StringBuilder("Overdue ledger entries:\n");
        BigDecimal getBack = BigDecimal.ZERO, owe = BigDecimal.ZERO;
        for (LedgerEntry e : overdue) {
            LocalDate ref = e.getDueDate() != null ? e.getDueDate() : e.getTxnDate();
            long days = ChronoUnit.DAYS.between(ref, today);
            String dir = e.getDirection() == LedgerEntry.Direction.GIVE ? "to receive" : "to pay back";
            if (e.getDirection() == LedgerEntry.Direction.GIVE) getBack = getBack.add(e.getAmount());
            else owe = owe.add(e.getAmount());
            sb.append("  \u2022 ").append(e.getPersonName()).append("  \u20B9")
              .append(money(e.getAmount())).append("  (").append(dir).append(")  ")
              .append(days).append(" day(s) overdue\n");
        }
        sb.append("Total to receive: \u20B9").append(money(getBack))
          .append(" | Total to pay back: \u20B9").append(money(owe));
        return sb.toString();
    }

    // ----- Merchant / description search helper -----

    private BigDecimal sumExpensesByDescription(int userId, YearMonth ym, String needle)
            throws ExpenseTrackerException {
        if (needle == null) return BigDecimal.ZERO;
        String want = needle.toLowerCase(Locale.ROOT).trim();
        if (want.isEmpty()) return BigDecimal.ZERO;
        List<Expense> rows = expenseService.listExpensesBetween(userId, ym.atDay(1), ym.atEndOfMonth());
        BigDecimal total = BigDecimal.ZERO;
        for (Expense e : rows) {
            String d = e.getDescription();
            if (d != null && d.toLowerCase(Locale.ROOT).contains(want)) total = total.add(e.getAmount());
        }
        return total;
    }

    // ----- Fuzzy category suggestion -----

    private String categorySuggestion(int userId, YearMonth ym, String typed)
            throws ExpenseTrackerException {
        List<CategorySpend> cats = analyticsService.categoryTotals(userId, ym.getMonthValue(), ym.getYear());
        if (cats == null || cats.isEmpty()) return null;
        String want = typed.toLowerCase(Locale.ROOT);
        // Rank by Levenshtein distance + prefix bonus
        TreeMap<Integer, List<String>> ranked = new TreeMap<>();
        for (CategorySpend c : cats) {
            String name = c.getCategoryName();
            if (name == null) continue;
            int d = levenshtein(want, name.toLowerCase(Locale.ROOT));
            ranked.computeIfAbsent(d, k -> new ArrayList<>()).add(name);
        }
        if (ranked.isEmpty()) return null;
        List<String> picks = new ArrayList<>();
        for (List<String> bucket : ranked.values()) {
            for (String s : bucket) {
                if (picks.size() == 3) break;
                if (!picks.contains(s)) picks.add(s);
            }
            if (picks.size() == 3) break;
        }
        if (picks.isEmpty()) return null;
        return "Did you mean: " + String.join(", ", picks) + "?";
    }

    private static int levenshtein(String a, String b) {
        if (a == null) a = ""; if (b == null) b = "";
        int[] prev = new int[b.length() + 1];
        int[] curr = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            curr[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev; prev = curr; curr = tmp;
        }
        return prev[b.length()];
    }

    /** Decide whether the user is asking a what-if prepayment question. */
    private static boolean looksLikePrepay(String q) {
        boolean hasLoanWord = matchesAny(q, "loan", "emi");
        if (!hasLoanWord) return false;
        return matchesAny(q,
                "prepay", "pre-pay", "pay extra", "extra payment",
                "pay off", "payoff", "pay down",
                "if i pay", "what if", "what happens", "scenario",
                "lump", "lump sum", "lumpsum",
                "close early", "early closure", "foreclose");
    }

    /**
     * Run a one-time extra-payment simulation against the loan the user
     * named (matched by loan type or bank name). Compares the existing
     * amortisation tail to a tail with one lump-sum prepayment applied
     * after this month's EMI, keeping the EMI fixed.
     */
    private String prepayAnswer(int userId, String q) throws ExpenseTrackerException {
        List<Loan> loans = loanService.list(userId);
        List<Loan> active = new ArrayList<>();
        for (Loan l : loans) if (l.isActive()) active.add(l);
        if (active.isEmpty()) return "You have no active loans to simulate against.";

        Loan target = pickLoan(active, q);
        if (target == null) {
            StringBuilder names = new StringBuilder();
            for (Loan l : active) {
                if (names.length() > 0) names.append(", ");
                names.append(l.getLoanType()).append(" (").append(l.getBankName()).append(')');
            }
            return "I couldn't tell which loan you meant. Try naming it, e.g. "
                    + "\"prepay 200000 on education loan\". Active loans: " + names + ".";
        }

        BigDecimal extra = parseAmount(q);
        if (extra == null || extra.signum() <= 0) {
            return "How much would you like to prepay? Example: "
                    + "\"if I pay 200000 extra on " + target.getLoanType().toLowerCase(Locale.ROOT)
                    + " loan, what happens?\"";
        }

        // ---- Inputs -----------------------------------------------------
        BigDecimal emi    = target.getEmiAmount();
        BigDecimal annual = target.getInterestRate();      // %, e.g. 8.40
        int paid          = target.getEmisPaid() == null ? 0 : target.getEmisPaid();
        int tenure        = target.getTenureMonths() == null ? 0 : target.getTenureMonths();
        int remaining     = Math.max(0, tenure - paid);

        if (emi == null || annual == null || emi.signum() <= 0 || remaining == 0) {
            return "I can't simulate \"" + target.getLoanType() + "\" \u2014 it's missing rate or EMI data.";
        }

        // Monthly rate as decimal: e.g. 8.40% -> 0.007
        BigDecimal r = annual.divide(BigDecimal.valueOf(1200), 10, RoundingMode.HALF_UP);

        // Outstanding principal (amortised) at the start of next month.
        BigDecimal outstanding = outstandingPrincipal(target, r, remaining);
        if (outstanding.signum() <= 0) {
            return target.getLoanType() + " loan is already fully paid.";
        }

        if (extra.compareTo(outstanding) >= 0) {
            // Lump sum pays the loan off entirely.
            BigDecimal scheduledInterest = emi.multiply(BigDecimal.valueOf(remaining))
                                              .subtract(outstanding).max(BigDecimal.ZERO);
            return new StringBuilder()
                .append("\u20B9").append(money(extra)).append(" on ").append(target.getLoanType())
                .append(" loan (").append(target.getBankName()).append(") would close it this month.\n")
                .append("  \u2022 Current outstanding principal: \u20B9").append(money(outstanding)).append('\n')
                .append("  \u2022 Interest you would have paid over the next ").append(remaining)
                .append(" EMIs: \u20B9").append(money(scheduledInterest)).append('\n')
                .append("  \u2022 EMIs saved: ").append(remaining).append('\n')
                .append("  \u2022 You only need \u20B9").append(money(outstanding))
                .append(" to fully close it; anything above that is excess.")
                .toString();
        }

        // ---- Scenario A: keep paying EMI to term, no prepayment --------
        BigDecimal totalPayableA = emi.multiply(BigDecimal.valueOf(remaining));
        BigDecimal interestA     = totalPayableA.subtract(outstanding).max(BigDecimal.ZERO);

        // ---- Scenario B: lump sum applied after this month's EMI -------
        // New principal after one EMI and the extra payment.
        BigDecimal interestThisMonth = outstanding.multiply(r).setScale(2, RoundingMode.HALF_UP);
        BigDecimal principalThisMonth = emi.subtract(interestThisMonth).max(BigDecimal.ZERO);
        BigDecimal principalAfter = outstanding.subtract(principalThisMonth).subtract(extra);
        if (principalAfter.signum() < 0) principalAfter = BigDecimal.ZERO;

        // Number of months remaining keeping the same EMI.
        int monthsB = monthsToClose(principalAfter, emi, r);
        // +1 for the EMI we paid this month.
        int totalMonthsB = monthsB + 1;

        BigDecimal totalPaidB = emi.multiply(BigDecimal.valueOf(totalMonthsB)).add(extra);
        BigDecimal interestB  = totalPaidB.subtract(outstanding).max(BigDecimal.ZERO);

        int monthsSaved   = remaining - totalMonthsB;
        BigDecimal intSaved = interestA.subtract(interestB).max(BigDecimal.ZERO);

        StringBuilder sb = new StringBuilder();
        sb.append("Prepayment scenario for ").append(target.getLoanType())
          .append(" loan (").append(target.getBankName()).append("):\n");
        sb.append("  \u2022 Current outstanding principal: \u20B9").append(money(outstanding)).append('\n');
        sb.append("  \u2022 EMI: \u20B9").append(money(emi))
          .append("   Rate: ").append(annual.setScale(2, RoundingMode.HALF_UP).toPlainString()).append("% p.a.\n");
        sb.append("\nWithout prepayment:\n");
        sb.append("  \u2022 ").append(remaining).append(" more EMIs, total payable \u20B9")
          .append(money(totalPayableA)).append(" (interest \u20B9").append(money(interestA)).append(")\n");
        sb.append("\nIf you pay \u20B9").append(money(extra)).append(" extra this month:\n");
        sb.append("  \u2022 New principal next month: \u20B9").append(money(principalAfter)).append('\n');
        sb.append("  \u2022 Loan closes in ").append(totalMonthsB).append(" months instead of ")
          .append(remaining).append(" \u2014 saves ").append(monthsSaved).append(" EMIs\n");
        sb.append("  \u2022 Total you pay: \u20B9").append(money(totalPaidB))
          .append(" (interest \u20B9").append(money(interestB)).append(")\n");
        sb.append("  \u2022 Interest saved: \u20B9").append(money(intSaved));

        return sb.toString();
    }

    /** Outstanding principal at the start of next month, derived from current EMI / rate / remaining tenure. */
    private static BigDecimal outstandingPrincipal(Loan loan, BigDecimal r, int remaining) {
        // PV of an annuity: P = EMI * (1 - (1+r)^-n) / r
        BigDecimal emi = loan.getEmiAmount();
        if (r.signum() == 0) {
            return emi.multiply(BigDecimal.valueOf(remaining)).setScale(2, RoundingMode.HALF_UP);
        }
        double rd = r.doubleValue();
        double pv = emi.doubleValue() * (1.0 - Math.pow(1.0 + rd, -remaining)) / rd;
        return BigDecimal.valueOf(pv).setScale(2, RoundingMode.HALF_UP);
    }

    /** Number of months needed to pay down `principal` at fixed `emi` and monthly rate `r`. */
    private static int monthsToClose(BigDecimal principal, BigDecimal emi, BigDecimal r) {
        if (principal.signum() <= 0) return 0;
        if (r.signum() == 0) {
            return (int) Math.ceil(principal.doubleValue() / emi.doubleValue());
        }
        double rd = r.doubleValue();
        double p  = principal.doubleValue();
        double e  = emi.doubleValue();
        // EMI must cover the first month's interest, otherwise the loan never closes.
        if (e <= p * rd) return Integer.MAX_VALUE / 2;
        double n = -Math.log(1.0 - (p * rd) / e) / Math.log(1.0 + rd);
        return (int) Math.ceil(n);
    }

    /** Find the loan the user named, falling back to the only active loan if there is just one. */
    private static Loan pickLoan(List<Loan> active, String q) {
        for (Loan l : active) {
            String type = l.getLoanType() == null ? "" : l.getLoanType().toLowerCase(Locale.ROOT);
            String bank = l.getBankName()  == null ? "" : l.getBankName().toLowerCase(Locale.ROOT);
            if (!type.isEmpty() && q.contains(type)) return l;
            if (!bank.isEmpty() && q.contains(bank)) return l;
        }
        return active.size() == 1 ? active.get(0) : null;
    }

    /** Pull the first plain number out of the query, handling commas and "lakh"/"k" suffixes. */
    private static BigDecimal parseAmount(String q) {
        // 1) "2 lakh", "2.5 lakh", "2 lac"
        Matcher lk = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(lakh|lac|l\\b)").matcher(q);
        if (lk.find()) {
            return new BigDecimal(lk.group(1)).multiply(new BigDecimal("100000"));
        }
        // 2) "200k"
        Matcher k = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*k\\b").matcher(q);
        if (k.find()) {
            return new BigDecimal(k.group(1)).multiply(new BigDecimal("1000"));
        }
        // 3) plain digits, allow commas: 2,00,000 or 200000
        Matcher n = Pattern.compile("(\\d[\\d,]*(?:\\.\\d+)?)").matcher(q);
        if (n.find()) {
            String raw = n.group(1).replace(",", "");
            try { return new BigDecimal(raw); } catch (NumberFormatException ignore) { /* fallthrough */ }
        }
        return null;
    }

    private String savingsTip(int userId) throws ExpenseTrackerException {
        YearMonth ym = YearMonth.now();
        List<CategorySpend> cats = new ArrayList<>(
                analyticsService.categoryTotals(userId, ym.getMonthValue(), ym.getYear()));
        if (cats.isEmpty()) {
            return "Log a few expenses first \u2014 once I see your spending I can suggest where to cut back.";
        }
        cats.sort(Comparator.comparing(CategorySpend::getTotal).reversed());
        CategorySpend top = cats.get(0);
        BigDecimal trim = top.getTotal().multiply(new BigDecimal("0.10"))
                                        .setScale(2, RoundingMode.HALF_UP);
        return "Your biggest category this month is \"" + top.getCategoryName()
                + "\" at \u20B9" + money(top.getTotal())
                + ". Trimming it by 10% would save you about \u20B9" + money(trim) + ".";
    }

    // -------------------------------------------------------------- helpers

    private BigDecimal sumExpenses(int userId, YearMonth ym, String category)
            throws ExpenseTrackerException {
        LocalDate from = ym.atDay(1);
        LocalDate to   = ym.atEndOfMonth();
        List<Expense> rows = expenseService.listExpensesBetween(userId, from, to);
        String want = category.toLowerCase(Locale.ROOT).trim();
        BigDecimal total = BigDecimal.ZERO;
        for (Expense e : rows) {
            String name = e.getCategoryName();
            if (name != null && name.toLowerCase(Locale.ROOT).contains(want)) {
                total = total.add(e.getAmount());
            }
        }
        return total;
    }

    private static boolean matchesAny(String q, String... needles) {
        for (String n : needles) if (q.contains(n)) return true;
        return false;
    }

    /** Pulls "food" out of "spent on food", "for food", "in food". */
    private static String parseCategory(String q) {
        Matcher m = P_CATEGORY.matcher(q);
        if (!m.find()) return null;
        String c = m.group(1).trim();
        // Strip trailing time/filler words so "food this month" -> "food".
        for (String stop : new String[]{
                " this month", " last month", " this year", " last year",
                " entire month", " whole month", " current month",
                " today", " yesterday" }) {
            int i = c.indexOf(stop);
            if (i >= 0) { c = c.substring(0, i); break; }
        }
        // Strip month names if they leaked in.
        for (Month mm : Month.values()) {
            String name = mm.name().toLowerCase(Locale.ROOT);
            if (c.endsWith(" " + name)) c = c.substring(0, c.length() - name.length() - 1);
        }
        c = c.trim();
        if (c.isEmpty()) return null;
        // Reject obvious non-categories (time / filler phrases).
        switch (c) {
            case "this": case "last": case "the": case "my": case "a": case "an":
            case "this month": case "last month": case "this year": case "last year":
            case "entire month": case "whole month": case "current month":
            case "this entire month": case "the entire month":
            case "today": case "yesterday": case "total": case "all": case "everything":
                return null;
            default: return c;
        }
    }

    /** Best-effort month parser: "this month" / "last month" / "may" / "may 2026". */
    private static YearMonth parseMonth(String q) {
        YearMonth now = YearMonth.now();
        if (q.contains("last month")) return now.minusMonths(1);
        if (q.contains("this month") || q.contains("current month")) return now;
        for (Month m : Month.values()) {
            String name = m.name().toLowerCase(Locale.ROOT);
            if (q.contains(name)) {
                // optional 4-digit year nearby
                Matcher y = Pattern.compile("(20\\d{2})").matcher(q);
                int year = y.find() ? Integer.parseInt(y.group(1)) : now.getYear();
                return YearMonth.of(year, m);
            }
        }
        return now;
    }

    private static String humanMonth(YearMonth ym) {
        return ym.getMonth().name().charAt(0)
                + ym.getMonth().name().substring(1).toLowerCase(Locale.ROOT)
                + " " + ym.getYear();
    }

    private static String money(BigDecimal v) {
        if (v == null) return "0.00";
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    // ====================================================================
    // ============== HIGH-IMPACT FEATURES (latest batch) ================
    // ====================================================================

    // ----- Hinglish input normalisation -----

    /** Common Hindi/Hinglish keywords mapped to English equivalents we already match. */
    private static final Map<String, String> HINGLISH = new LinkedHashMap<>();
    static {
        // Order matters \u2014 multi-word phrases first so we don't double-replace.
        HINGLISH.put("is mahine",     "this month");
        HINGLISH.put("iss mahine",    "this month");
        HINGLISH.put("iss mahina",    "this month");
        HINGLISH.put("is mahina",     "this month");
        HINGLISH.put("pichla mahine", "last month");
        HINGLISH.put("pichle mahine", "last month");
        HINGLISH.put("pichla mahina", "last month");
        HINGLISH.put("agla mahine",   "next month");
        HINGLISH.put("agla mahina",   "next month");
        HINGLISH.put("is hafte",      "this week");
        HINGLISH.put("pichla hafta",  "last week");
        HINGLISH.put("pichle hafte",  "last week");
        HINGLISH.put("aaj",           "today");
        HINGLISH.put("kal",           "yesterday");
        HINGLISH.put("kitna kharcha", "how much spend");
        HINGLISH.put("kitna kharch",  "how much spend");
        HINGLISH.put("kitna",         "how much");
        HINGLISH.put("kharcha",       "spend");
        HINGLISH.put("kharch",        "spend");
        HINGLISH.put("mahina",        "month");
        HINGLISH.put("mahine",        "month");
        HINGLISH.put("hafte",         "week");
        HINGLISH.put("hafta",         "week");
        HINGLISH.put("saal",          "year");
        HINGLISH.put("bachat",        "saving");
        HINGLISH.put("karz",          "loan");
        HINGLISH.put("udhar",         "owe");
        HINGLISH.put("nivesh",        "investment");
        HINGLISH.put("paisa",         "money");
        HINGLISH.put("paise",         "money");
        HINGLISH.put("khana",         "food");
        HINGLISH.put("yatra",         "travel");
        HINGLISH.put("ghar ka kharcha", "house spend");
    }

    private static String normalizeHinglish(String q) {
        if (q == null || q.isEmpty()) return q;
        String s = q;
        for (Map.Entry<String, String> e : HINGLISH.entrySet()) {
            // word-boundary-ish replacement; \\b doesn't always cope with multi-word keys
            s = s.replace(e.getKey(), e.getValue());
        }
        return s;
    }

    // ----- Follow-up memory -----

    /**
     * If the message looks like a short follow-up ("and last month?", "what about food?",
     * "in may", "by category") we graft the previous intent's keyword in front so the
     * existing intent cascade still picks it up.
     */
    private static String expandFollowUp(String q, ChatContext ctx) {
        if (ctx == null || ctx.getLastIntent() == null) return q;
        String trimmed = q.trim();
        if (trimmed.split("\\s+").length > 6) return q;     // not a short follow-up

        boolean follow =
                trimmed.startsWith("and ") || trimmed.startsWith("&") ||
                trimmed.startsWith("what about") || trimmed.startsWith("how about") ||
                trimmed.startsWith("vs ") || trimmed.startsWith("versus ") ||
                trimmed.equals("by category") || trimmed.startsWith("by category") ||
                trimmed.startsWith("for ") || trimmed.startsWith("in ") || trimmed.startsWith("on ") ||
                trimmed.equals("same for last month") ||
                trimmed.equals("same") || trimmed.equals("also") ||
                trimmed.equals("now last month") || trimmed.equals("now this month");
        if (!follow) return q;

        // "by category" after a spend question means \"give me a breakdown\" instead.
        if (trimmed.contains("by category") && "spend".equals(ctx.getLastIntent())) {
            return "breakdown " + trimmed;
        }
        if ((trimmed.startsWith("vs ") || trimmed.startsWith("versus "))
                && trimmed.contains("month")) {
            return "compare " + trimmed;
        }

        String prefix;
        switch (ctx.getLastIntent()) {
            case "spend":           prefix = "how much did i spend"; break;
            case "breakdown":       prefix = "breakdown"; break;
            case "list":            prefix = "list expenses"; break;
            case "compare":         prefix = "compare"; break;
            case "biggest":         prefix = "biggest expense"; break;
            case "average":         prefix = "average daily spend"; break;
            case "forecast":        prefix = "predict spending"; break;
            case "recent":          prefix = "what did i spend"; break;
            case "afford":          prefix = "how much can i afford"; break;
            case "budget":          prefix = "budget"; break;
            case "top-categories":  prefix = "top categories"; break;
            case "weekly":          prefix = "weekly summary"; break;
            case "savings-goal":    prefix = "save"; break;
            default:                return q;
        }
        return (prefix + " " + trimmed).trim();
    }

    // ----- Weekly digest -----

    private static boolean looksLikeWeeklyDigest(String q) {
        return q.contains("weekly summary") || q.contains("weekly digest")
                || q.contains("week summary") || q.contains("this week summary")
                || q.equals("weekly") || q.equals("digest")
                || q.contains("week digest");
    }

    private String weeklyDigestAnswer(int userId) throws ExpenseTrackerException {
        LocalDate today = LocalDate.now();
        LocalDate thisFrom = today.minusDays(6);
        LocalDate prevFrom = today.minusDays(13);
        LocalDate prevTo   = today.minusDays(7);

        List<Expense> thisWeek = expenseService.listExpensesBetween(userId, thisFrom, today);
        List<Expense> prevWeek = expenseService.listExpensesBetween(userId, prevFrom, prevTo);

        BigDecimal thisTotal = BigDecimal.ZERO;
        for (Expense e : thisWeek) thisTotal = thisTotal.add(e.getAmount());
        BigDecimal prevTotal = BigDecimal.ZERO;
        for (Expense e : prevWeek) prevTotal = prevTotal.add(e.getAmount());

        if (thisWeek.isEmpty() && prevWeek.isEmpty()) {
            return "No spending logged in the past two weeks.";
        }

        // Top category this week
        Map<String, BigDecimal> byCat = new LinkedHashMap<>();
        for (Expense e : thisWeek) {
            byCat.merge(safe(e.getCategoryName()), e.getAmount(), BigDecimal::add);
        }
        String topCatLabel = "\u2014";
        BigDecimal topCatAmt = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> en : byCat.entrySet()) {
            if (en.getValue().compareTo(topCatAmt) > 0) {
                topCatAmt = en.getValue();
                topCatLabel = en.getKey().isEmpty() ? "(uncategorised)" : en.getKey();
            }
        }

        // Biggest single
        Expense big = null;
        for (Expense e : thisWeek) {
            if (big == null || e.getAmount().compareTo(big.getAmount()) > 0) big = e;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Weekly digest (").append(thisFrom).append(" \u2192 ").append(today).append("):\n");
        sb.append("  \u2022 Spent: \u20B9").append(money(thisTotal))
          .append(" across ").append(thisWeek.size()).append(" expense(s)  ")
          .append(deltaTag(thisTotal, prevTotal)).append('\n');
        sb.append("  \u2022 Daily average: \u20B9")
          .append(money(thisTotal.divide(BigDecimal.valueOf(7), 2, RoundingMode.HALF_UP)))
          .append('\n');
        sb.append("  \u2022 Top category: ").append(topCatLabel)
          .append(" \u2014 \u20B9").append(money(topCatAmt)).append('\n');
        if (big != null) {
            sb.append("  \u2022 Biggest single: \u20B9").append(money(big.getAmount()))
              .append(" on ").append(big.getExpenseDate())
              .append(" (").append(safe(big.getCategoryName())).append(")");
            if (big.getDescription() != null && !big.getDescription().isBlank()) {
                sb.append(" \u2014 ").append(big.getDescription().trim());
            }
            sb.append('\n');
        }
        sb.append("  \u2022 Vs previous 7 days: \u20B9").append(money(prevTotal)).append('.');
        return sb.toString();
    }

    // ----- Savings goal calculator -----

    private static boolean looksLikeSavingsGoal(String q) {
        // "save 50000 by december" / "save 50k in 6 months" / "goal 200000 by next year"
        if (!(q.contains("save") || q.contains("saving") || q.contains("goal") || q.contains("target")))
            return false;
        boolean hasDeadline = q.contains(" by ") || q.contains(" in ") || q.contains("month") || q.contains("year");
        return hasDeadline && Pattern.compile("\\d").matcher(q).find();
    }

    private String savingsGoalAnswer(int userId, String q) throws ExpenseTrackerException {
        BigDecimal goal = parseAmount(q);
        if (goal == null || goal.signum() <= 0) {
            return "Tell me an amount and a deadline. Example: \"save 50000 by December\" or \"save 200000 in 12 months\".";
        }
        int months = parseMonthsUntilDeadline(q);
        if (months <= 0) {
            return "That deadline is in the past. Try a future month, e.g. \"save 50000 by December\".";
        }
        BigDecimal perMonth = goal.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
        BigDecimal avgSpend = averageOfLastMonths(userId, 3);

        StringBuilder sb = new StringBuilder();
        sb.append("Savings goal: \u20B9").append(money(goal))
          .append(" in ").append(months).append(" month").append(months == 1 ? "" : "s").append(".\n");
        sb.append("  \u2022 You need to set aside \u20B9").append(money(perMonth)).append("/month.\n");
        if (avgSpend.signum() > 0) {
            sb.append("  \u2022 Your recent average monthly spend is \u20B9").append(money(avgSpend)).append(".\n");
            sb.append("  \u2022 To save \u20B9").append(money(perMonth))
              .append("/month you need either that much extra income, or to trim spending by the same amount.");
        } else {
            sb.append("  \u2022 Log a few months of expenses and I can compare this to your current outflow.");
        }
        return sb.toString();
    }

    /** Try to figure out how many whole months until the deadline in the query. */
    private static int parseMonthsUntilDeadline(String q) {
        YearMonth now = YearMonth.now();

        Matcher mIn = Pattern.compile("in\\s+(\\d+)\\s+month").matcher(q);
        if (mIn.find()) {
            try { return Math.max(1, Integer.parseInt(mIn.group(1))); }
            catch (NumberFormatException ignore) { /* fall through */ }
        }
        Matcher mY = Pattern.compile("in\\s+(\\d+)\\s+year").matcher(q);
        if (mY.find()) {
            try { return Math.max(1, Integer.parseInt(mY.group(1)) * 12); }
            catch (NumberFormatException ignore) { /* fall through */ }
        }
        for (Month m : Month.values()) {
            String name = m.name().toLowerCase(Locale.ROOT);
            if (q.contains("by " + name) || q.contains("by next " + name) || q.contains("till " + name)) {
                Matcher y = Pattern.compile("(20\\d{2})").matcher(q);
                int year = y.find() ? Integer.parseInt(y.group(1))
                        : (m.getValue() < now.getMonthValue() ? now.getYear() + 1 : now.getYear());
                YearMonth deadline = YearMonth.of(year, m);
                int diff = (deadline.getYear() - now.getYear()) * 12 + (deadline.getMonthValue() - now.getMonthValue());
                return Math.max(0, diff);
            }
        }
        if (q.contains("by next year")) {
            return (12 - now.getMonthValue()) + 12;
        }
        if (q.contains("end of year") || q.contains("by year end") || q.contains("by december")) {
            return Math.max(1, 12 - now.getMonthValue());
        }
        return 0;
    }

    // ----- Best / worst holding -----

    private static boolean looksLikeBestWorstHolding(String q) {
        boolean holding = q.contains("holding") || q.contains("stock") || q.contains("investment")
                || q.contains("portfolio") || q.contains("asset");
        boolean bestWorst = q.contains("best") || q.contains("top performer") || q.contains("top gainer")
                || q.contains("worst") || q.contains("loser") || q.contains("dragging")
                || q.contains("underperform");
        return holding && bestWorst;
    }

    private String bestWorstHoldingAnswer(int userId, String q) throws ExpenseTrackerException {
        List<InvestmentView> views = investmentService.list(userId);
        if (views == null || views.isEmpty()) return "You haven't recorded any investments yet.";

        List<InvestmentView> sorted = new ArrayList<>(views);
        sorted.sort(Comparator.comparing(InvestmentView::getProfitLoss).reversed());
        InvestmentView best  = sorted.get(0);
        InvestmentView worst = sorted.get(sorted.size() - 1);

        StringBuilder sb = new StringBuilder();
        sb.append("Best performer: ").append(best.getInvestment().getAssetName())
          .append(" \u2014 P/L \u20B9").append(money(best.getProfitLoss()))
          .append(" (").append(money(best.getProfitLossPercent())).append("%)\n");
        sb.append("Worst performer: ").append(worst.getInvestment().getAssetName())
          .append(" \u2014 P/L \u20B9").append(money(worst.getProfitLoss()))
          .append(" (").append(money(worst.getProfitLossPercent())).append("%)");
        if (sorted.size() >= 3) {
            sb.append("\n\nFull ranking:\n");
            int i = 1;
            for (InvestmentView v : sorted) {
                sb.append("  ").append(i++).append(". ")
                  .append(v.getInvestment().getAssetName()).append("  \u20B9")
                  .append(money(v.getProfitLoss())).append(" (")
                  .append(money(v.getProfitLossPercent())).append("%)\n");
            }
        }
        return sb.toString().trim();
    }

    // ----- Duplicate expense finder -----

    private static boolean looksLikeDuplicate(String q) {
        return q.contains("duplicate") || q.contains("duplicates")
                || q.contains("double charged") || q.contains("charged twice")
                || q.contains("same entry") || q.contains("repeat expense");
    }

    private String duplicatesAnswer(int userId, String q) throws ExpenseTrackerException {
        YearMonth ym = parseMonth(q);
        boolean recent = q.contains("last 90") || q.contains("recent");
        LocalDate from = recent ? LocalDate.now().minusDays(90) : ym.atDay(1);
        LocalDate to   = recent ? LocalDate.now() : ym.atEndOfMonth();

        List<Expense> rows = expenseService.listExpensesBetween(userId, from, to);
        Map<String, List<Expense>> groups = new LinkedHashMap<>();
        for (Expense e : rows) {
            String key = e.getExpenseDate() + "|"
                    + e.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString() + "|"
                    + safe(e.getCategoryName()).toLowerCase(Locale.ROOT);
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(e);
        }

        List<List<Expense>> hits = new ArrayList<>();
        for (List<Expense> g : groups.values()) {
            if (g.size() > 1) hits.add(g);
        }
        if (hits.isEmpty()) {
            return "No obvious duplicate expenses found between " + from + " and " + to + ".";
        }

        StringBuilder sb = new StringBuilder("Possible duplicates between " + from + " and " + to + ":\n");
        BigDecimal extra = BigDecimal.ZERO;
        int shown = 0;
        for (List<Expense> g : hits) {
            if (shown == 10) { sb.append("  \u2026 and ").append(hits.size() - shown).append(" more groups.\n"); break; }
            Expense first = g.get(0);
            sb.append("  \u2022 ").append(first.getExpenseDate())
              .append("  \u20B9").append(money(first.getAmount()))
              .append("  ").append(safe(first.getCategoryName()))
              .append("  \u00d7").append(g.size());
            String desc = first.getDescription();
            if (desc != null && !desc.isBlank()) sb.append("  \u2014 ").append(desc.trim());
            sb.append('\n');
            extra = extra.add(first.getAmount().multiply(BigDecimal.valueOf(g.size() - 1)));
            shown++;
        }
        sb.append("If these are real duplicates, removing them would reduce your total by \u20B9")
          .append(money(extra)).append('.');
        return sb.toString();
    }

    // ----- ChatContext (per-session conversation state) -----

    /**
     * Small bag of conversation state. The servlet stores one of these in the
     * HttpSession and passes it to {@link #answer(int, String, ChatContext)}
     * so we can remember the last intent (for follow-ups) and the debug toggle.
     */
    public static class ChatContext implements java.io.Serializable {
        private static final long serialVersionUID = 1L;
        private String lastIntent;
        private String lastQuery;
        private boolean debug;

        public String  getLastIntent()             { return lastIntent; }
        public void    setLastIntent(String v)     { this.lastIntent = v; }
        public String  getLastQuery()              { return lastQuery; }
        public void    setLastQuery(String v)      { this.lastQuery = v; }
        public boolean isDebug()                   { return debug; }
        public void    setDebug(boolean v)         { this.debug = v; }
    }
}

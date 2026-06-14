package com.expensetracker.ai;

import com.expensetracker.dao.AnalyticsDAO;
import com.expensetracker.dao.ExpenseDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Category;
import com.expensetracker.model.CategorySpend;
import com.expensetracker.model.Expense;
import com.expensetracker.service.CategoryService;
import com.expensetracker.exception.InvalidInputException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Offline "AI" client.
 *
 * Three independent algorithms, deliberately simple so they can be read
 * top-to-bottom by anyone learning the codebase:
 *
 *   1. suggestCategory(): keyword lookup first, then a small multinomial
 *      naive-Bayes classifier trained on the user's own past expenses.
 *   2. generateInsights(): month-over-month deltas, biggest single
 *      expense, weekday vs weekend ratio, top-spending category.
 *   3. recommendBudgets(): rounded 75th-percentile of historical monthly
 *      spend per category, plus a 10% buffer.
 *
 * Everything runs in-process \u2014 no network, no API key, deterministic
 * given the same input.
 */
public class LocalAiClient implements AiClient {

    // --- collaborators -------------------------------------------------------

    private final ExpenseDAO expenseDAO;
    private final AnalyticsDAO analyticsDAO;
    private final CategoryService categoryService;

    /** "User taught us X" pairs; survives only for this JVM session. */
    private final List<TrainingRow> learned = Collections.synchronizedList(new ArrayList<>());

    public LocalAiClient(ExpenseDAO expenseDAO,
                         AnalyticsDAO analyticsDAO,
                         CategoryService categoryService) {
        this.expenseDAO = expenseDAO;
        this.analyticsDAO = analyticsDAO;
        this.categoryService = categoryService;
    }

    @Override
    public String describe() {
        return "local rules + history (no network)";
    }

    // ========================================================================
    // 1) Category suggestion
    // ========================================================================

    @Override
    public CompletableFuture<Optional<CategorySuggestion>> suggestCategory(String description) {
        // Local impl is CPU-only; completedFuture keeps the public API uniform
        // with the eventual HTTP impl which really would be async.
        return CompletableFuture.completedFuture(suggestSync(description));
    }

    private Optional<CategorySuggestion> suggestSync(String description) {
        if (description == null || description.isBlank()) return Optional.empty();
        String normalised = description.toLowerCase();

        // -- pass 1: rule book -----------------------------------------------
        for (Map.Entry<String, String> rule : KEYWORDS.entrySet()) {
            if (containsWord(normalised, rule.getKey())) {
                Category cat = lookupByName(rule.getValue());
                if (cat != null) {
                    return Optional.of(new CategorySuggestion(
                            cat.getCategoryId(), cat.getName(), 0.90,
                            "matched keyword '" + rule.getKey() + "'"));
                }
            }
        }

        // -- pass 2: naive Bayes on the user's own training data --------------
        return classifyBayes(normalised);
    }

    @Override
    public void recordCategorization(String description, int categoryId) {
        if (description == null || description.isBlank()) return;
        learned.add(new TrainingRow(tokenize(description.toLowerCase()), categoryId));
    }

    // ---- naive Bayes core --------------------------------------------------

    private Optional<CategorySuggestion> classifyBayes(String normalisedDescription) {
        List<String> tokens = tokenize(normalisedDescription);
        if (tokens.isEmpty() || learned.isEmpty()) return Optional.empty();

        // Build per-category token counts and total token counts (Laplace smoothed).
        Map<Integer, Integer> docsPerCat = new HashMap<>();
        Map<Integer, Map<String, Integer>> wordCounts = new HashMap<>();
        Map<Integer, Integer> totalWordsPerCat = new HashMap<>();
        Set<String> vocab = new HashSet<>();

        synchronized (learned) {
            for (TrainingRow row : learned) {
                docsPerCat.merge(row.categoryId, 1, Integer::sum);
                Map<String, Integer> per = wordCounts.computeIfAbsent(row.categoryId, k -> new HashMap<>());
                for (String w : row.tokens) {
                    per.merge(w, 1, Integer::sum);
                    totalWordsPerCat.merge(row.categoryId, 1, Integer::sum);
                    vocab.add(w);
                }
            }
        }

        int vocabSize = vocab.size();
        int totalDocs = docsPerCat.values().stream().mapToInt(Integer::intValue).sum();

        int bestCat = -1;
        double bestScore = Double.NEGATIVE_INFINITY;
        double runnerUp = Double.NEGATIVE_INFINITY;

        // log P(cat) + sum log P(word | cat)
        for (Map.Entry<Integer, Integer> e : docsPerCat.entrySet()) {
            int cat = e.getKey();
            double logP = Math.log((double) e.getValue() / totalDocs);
            Map<String, Integer> counts = wordCounts.get(cat);
            int catTotal = totalWordsPerCat.getOrDefault(cat, 0);

            for (String w : tokens) {
                int cw = counts.getOrDefault(w, 0);
                // Add-1 smoothing: (count + 1) / (total + |V|)
                logP += Math.log((cw + 1.0) / (catTotal + vocabSize));
            }
            if (logP > bestScore) {
                runnerUp = bestScore;
                bestScore = logP;
                bestCat = cat;
            } else if (logP > runnerUp) {
                runnerUp = logP;
            }
        }
        if (bestCat == -1) return Optional.empty();

        // Convert "how much better than 2nd best" into a confidence in [0.4, 0.85].
        double margin = bestScore - runnerUp;        // both negative; difference is +
        double confidence = Math.min(0.85, 0.40 + Math.tanh(margin) * 0.45);

        Category cat = lookupById(bestCat);
        if (cat == null) return Optional.empty();

        return Optional.of(new CategorySuggestion(
                cat.getCategoryId(), cat.getName(), confidence,
                "naive-Bayes over " + totalDocs + " past expense(s)"));
    }

    // ========================================================================
    // 2) Spending insights
    // ========================================================================

    @Override
    public List<Insight> generateInsights(int userId, int month, int year)
            throws DatabaseException {

        List<Insight> out = new ArrayList<>();

        YearMonth ym = YearMonth.of(year, month);
        YearMonth prev = ym.minusMonths(1);

        BigDecimal thisMonth = analyticsDAO.monthlyTotal(userId, month, year);
        BigDecimal lastMonth = analyticsDAO.monthlyTotal(userId, prev.getMonthValue(), prev.getYear());

        // Headline number first.
        out.add(Insight.info("Total spent in " + ym + ": " + thisMonth));

        // Month-over-month delta (only meaningful if we had data last month).
        if (lastMonth.signum() > 0) {
            BigDecimal delta = thisMonth.subtract(lastMonth);
            BigDecimal pct = delta.divide(lastMonth, 4, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100))
                    .setScale(0, RoundingMode.HALF_UP);
            if (delta.signum() > 0) {
                Insight.Severity sev = pct.intValue() >= 25 ? Insight.Severity.WARN : Insight.Severity.INFO;
                out.add(new Insight(sev,
                        "Up " + pct + "% versus " + prev + " (was " + lastMonth + ")"));
            } else if (delta.signum() < 0) {
                out.add(Insight.info(
                        "Down " + pct.abs() + "% versus " + prev + " (was " + lastMonth + ") \u2014 nice"));
            }
        }

        // Top category for the month.
        List<CategorySpend> spends = analyticsDAO.categoryTotalsForMonth(userId, month, year);
        if (!spends.isEmpty()) {
            CategorySpend top = spends.get(0);    // already ORDER BY total DESC
            out.add(Insight.info(
                    "Top category: " + top.getCategoryName() + " (" + top.getTotal() + ")"));
        }

        // Biggest single expense + weekday/weekend breakdown.
        LocalDate from = ym.atDay(1);
        LocalDate to   = ym.atEndOfMonth();
        List<Expense> all = expenseDAO.findByUserBetween(userId, from, to);
        if (!all.isEmpty()) {
            Expense biggest = all.stream()
                    .max((a, b) -> a.getAmount().compareTo(b.getAmount()))
                    .orElseThrow();
            out.add(Insight.info("Biggest single expense: " + biggest.getAmount()
                    + " on " + biggest.getExpenseDate()
                    + (biggest.getDescription() == null ? "" : " (" + biggest.getDescription() + ")")));

            BigDecimal weekend = BigDecimal.ZERO, weekday = BigDecimal.ZERO;
            for (Expense e : all) {
                int dow = e.getExpenseDate().getDayOfWeek().getValue();
                if (dow >= 6) weekend = weekend.add(e.getAmount());
                else          weekday = weekday.add(e.getAmount());
            }
            if (weekday.signum() > 0 && weekend.signum() > 0) {
                BigDecimal ratio = weekend.divide(weekday, 2, RoundingMode.HALF_UP);
                if (ratio.compareTo(BigDecimal.valueOf(1.5)) > 0) {
                    out.add(Insight.warn(
                            "Weekend spend is " + ratio + "x weekday spend \u2014 social outings?"));
                }
            }
        } else {
            out.add(Insight.info("No expenses recorded for this month."));
        }

        return out;
    }

    // ========================================================================
    // 3) Budget recommendations
    // ========================================================================

    @Override
    public List<BudgetRecommendation> recommendBudgets(int userId)
            throws DatabaseException {

        // Pull the last 6 months of expenses to compute per-category history.
        YearMonth now = YearMonth.now();
        LocalDate from = now.minusMonths(6).atDay(1);
        LocalDate to   = now.atEndOfMonth();

        List<Expense> recent = expenseDAO.findByUserBetween(userId, from, to);
        if (recent.isEmpty()) {
            return List.of();
        }

        // Group: categoryId -> (yearMonth -> sum).
        Map<Integer, Map<YearMonth, BigDecimal>> byCatByMonth = new HashMap<>();
        for (Expense e : recent) {
            YearMonth m = YearMonth.from(e.getExpenseDate());
            byCatByMonth
                    .computeIfAbsent(e.getCategoryId(), k -> new HashMap<>())
                    .merge(m, e.getAmount(), BigDecimal::add);
        }

        List<BudgetRecommendation> out = new ArrayList<>();
        for (Map.Entry<Integer, Map<YearMonth, BigDecimal>> e : byCatByMonth.entrySet()) {
            int catId = e.getKey();
            List<BigDecimal> monthlyTotals = new ArrayList<>(e.getValue().values());

            BigDecimal p75 = percentile(monthlyTotals, 0.75);
            // 10% buffer, then round to nearest 50 for a "human" number.
            BigDecimal raw = p75.multiply(BigDecimal.valueOf(1.10));
            BigDecimal rounded = raw.divide(BigDecimal.valueOf(50), 0, RoundingMode.CEILING)
                    .multiply(BigDecimal.valueOf(50));

            Category cat = lookupById(catId);
            String name  = cat == null ? "category-id=" + catId : cat.getName();
            out.add(new BudgetRecommendation(catId, name, rounded,
                    "p75 of last " + monthlyTotals.size() + " month(s) + 10% buffer"));
        }

        // Overall: sum the per-category recommendations \u2014 simple, predictable.
        BigDecimal overall = out.stream()
                .map(BudgetRecommendation::suggestedLimit)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        out.add(new BudgetRecommendation(null, "Overall", overall,
                "sum of per-category recommendations"));

        out.sort((a, b) -> {
            // Overall row last; everything else alphabetically.
            if (a.categoryId() == null) return  1;
            if (b.categoryId() == null) return -1;
            return a.categoryName().compareToIgnoreCase(b.categoryName());
        });
        return out;
    }

    // ========================================================================
    // helpers
    // ========================================================================

    /** Match a whole word, not a substring \u2014 "bus" must not match "business". */
    private static boolean containsWord(String haystack, String needle) {
        int idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) != -1) {
            boolean leftOk  = idx == 0 || !Character.isLetterOrDigit(haystack.charAt(idx - 1));
            boolean rightOk = idx + needle.length() == haystack.length()
                    || !Character.isLetterOrDigit(haystack.charAt(idx + needle.length()));
            if (leftOk && rightOk) return true;
            idx += needle.length();
        }
        return false;
    }

    /** Split on anything that isn't a letter or digit; drop empty tokens. */
    private static List<String> tokenize(String s) {
        String[] parts = s.split("[^\\p{L}\\p{Nd}]+");
        List<String> out = new ArrayList<>(parts.length);
        for (String p : parts) if (!p.isEmpty()) out.add(p);
        return out;
    }

    private static BigDecimal percentile(List<BigDecimal> values, double p) {
        List<BigDecimal> sorted = new ArrayList<>(values);
        sorted.sort(BigDecimal::compareTo);
        if (sorted.isEmpty()) return BigDecimal.ZERO;
        int idx = (int) Math.ceil(p * sorted.size()) - 1;
        idx = Math.max(0, Math.min(sorted.size() - 1, idx));
        return sorted.get(idx);
    }

    private Category lookupByName(String name) {
        try {
            return categoryService.requireByName(name);
        } catch (InvalidInputException | DatabaseException ex) {
            return null;
        }
    }

    private Category lookupById(int id) {
        try {
            return categoryService.findById(id).orElse(null);
        } catch (DatabaseException ex) {
            return null;
        }
    }

    /** Tiny POJO for the in-memory training set. */
    private record TrainingRow(List<String> tokens, int categoryId) {}

    // ------------------------------------------------------------------------
    // The keyword dictionary. Order doesn't matter \u2014 first match wins.
    // Lowercase keys; must be standalone words in the description.
    // ------------------------------------------------------------------------
    private static final Map<String, String> KEYWORDS;
    static {
        Map<String, String> m = new HashMap<>();
        for (String w : Arrays.asList("uber", "ola", "cab", "taxi", "bus", "train", "metro", "petrol", "fuel", "diesel"))
            m.put(w, "Transport");
        for (String w : Arrays.asList("swiggy", "zomato", "restaurant", "lunch", "dinner", "breakfast", "coffee", "snack", "groceries", "grocery"))
            m.put(w, "Food");
        for (String w : Arrays.asList("netflix", "movie", "cinema", "spotify", "game", "concert"))
            m.put(w, "Entertainment");
        for (String w : Arrays.asList("amazon", "flipkart", "myntra", "shopping", "clothes", "shoes"))
            m.put(w, "Shopping");
        for (String w : Arrays.asList("electricity", "water", "rent", "wifi", "internet", "bill"))
            m.put(w, "Utilities");
        for (String w : Arrays.asList("doctor", "pharmacy", "medicine", "hospital", "clinic"))
            m.put(w, "Healthcare");
        for (String w : Arrays.asList("book", "course", "tuition", "udemy", "coursera", "fees"))
            m.put(w, "Education");
        KEYWORDS = Collections.unmodifiableMap(m);
    }
}

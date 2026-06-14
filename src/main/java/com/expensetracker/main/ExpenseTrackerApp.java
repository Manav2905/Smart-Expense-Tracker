package com.expensetracker.main;

import com.expensetracker.dao.AnalyticsDAO;
import com.expensetracker.dao.BudgetDAO;
import com.expensetracker.dao.CategoryDAO;
import com.expensetracker.dao.ExpenseDAO;
import com.expensetracker.dao.UserDAO;
import com.expensetracker.ai.AiClient;
import com.expensetracker.ai.AiClientFactory;
import com.expensetracker.ai.BudgetRecommendation;
import com.expensetracker.ai.CategorySuggestion;
import com.expensetracker.ai.Insight;
import com.expensetracker.dao.impl.AnalyticsDAOImpl;
import com.expensetracker.dao.impl.BudgetDAOImpl;
import com.expensetracker.dao.impl.CategoryDAOImpl;
import com.expensetracker.dao.impl.ExpenseDAOImpl;
import com.expensetracker.dao.impl.UserDAOImpl;
import com.expensetracker.exception.ExpenseTrackerException;
import com.expensetracker.model.Budget;
import com.expensetracker.model.BudgetStatus;
import com.expensetracker.model.Category;
import com.expensetracker.model.CategorySpend;
import com.expensetracker.model.Expense;
import com.expensetracker.model.MonthlyReport;
import com.expensetracker.model.User;
import com.expensetracker.service.AnalyticsService;
import com.expensetracker.service.BudgetService;
import com.expensetracker.service.CategoryService;
import com.expensetracker.service.ExpenseService;
import com.expensetracker.service.NotificationService;
import com.expensetracker.service.UserService;
import com.expensetracker.util.AppExecutors;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Scanner;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Entry point for the Phase 1 console app.
 *
 * Wires together the DAO and service layers manually (no DI framework yet)
 * and runs a two-level menu loop:
 *   - guest menu: register / login / quit
 *   - user menu : expense CRUD + reports + logout
 *
 * All checked exceptions thrown deeper in the stack are caught at the
 * menu boundary and shown as friendly messages. Stack traces stay out
 * of the user's face.
 */
public class ExpenseTrackerApp {

    private final ConsoleIO io;
    private final Session session = new Session();

    private final UserService userService;
    private final ExpenseService expenseService;
    private final CategoryService categoryService;
    private final BudgetService budgetService;
    private final AnalyticsService analyticsService;

    // Held so we can shut them down in the right order on exit:
    // notifications first (drains the queue), then the executor pool,
    // and Hikari last (via its own JVM hook in DBConnection).
    private final NotificationService notifications;
    private final AppExecutors execs;
    private final AiClient aiClient;

    public ExpenseTrackerApp(Scanner scanner) {
        this.io = new ConsoleIO(scanner);

        // Wire DAOs.
        UserDAO userDAO           = new UserDAOImpl();
        ExpenseDAO expenseDAO     = new ExpenseDAOImpl();
        CategoryDAO categoryDAO   = new CategoryDAOImpl();
        BudgetDAO budgetDAO       = new BudgetDAOImpl();
        AnalyticsDAO analyticsDAO = new AnalyticsDAOImpl();

        // Shared background thread pool — used by analytics and by the
        // notification worker for its async budget checks.
        this.execs = new AppExecutors();

        // Wire services with their DAOs (constructor injection).
        this.userService      = new UserService(userDAO);
        this.categoryService  = new CategoryService(categoryDAO);
        this.budgetService    = new BudgetService(budgetDAO);
        this.analyticsService = new AnalyticsService(analyticsDAO, budgetDAO, execs.analytics());

        // Notifications consume from a queue on their own worker thread
        // and call back into the analytics service to evaluate the budget.
        this.notifications    = new NotificationService(this.analyticsService);
        this.expenseService   = new ExpenseService(expenseDAO, notifications);

        // Default to the offline AI; an HTTP-backed one can be swapped in later
        // without touching anything else in this file.
        this.aiClient         = AiClientFactory.build(
                expenseDAO, analyticsDAO, categoryService, execs.analytics());
    }

    public static void main(String[] args) {
        try (Scanner sc = new Scanner(System.in)) {
            new ExpenseTrackerApp(sc).run();
        }
    }

    public void run() {
        printBanner();
        try {
            while (true) {
                if (!session.isLoggedIn()) {
                    if (!guestMenu()) return;     // user chose to quit
                } else {
                    userMenu();
                }
            }
        } catch (ExitRequested ex) {
            System.out.println();
            System.out.println("Input ended. Goodbye.");
        } finally {
            // Order matters: drain any pending alerts BEFORE shutting the
            // pools down. The Hikari pool is closed by its own JVM shutdown
            // hook after we return.
            notifications.shutdown();
            execs.shutdown();
        }
    }

    // ---------------------------------------------------------------- menus

    /** Returns false if the user wants to exit the application. */
    private boolean guestMenu() {
        System.out.println();
        System.out.println("------- Welcome -------");
        System.out.println("  1. Register");
        System.out.println("  2. Login");
        System.out.println("  0. Exit");
        int choice = io.readInt("choose: ");

        switch (choice) {
            case 1 -> safely(this::doRegister);
            case 2 -> safely(this::doLogin);
            case 0 -> {
                System.out.println("Goodbye.");
                return false;
            }
            default -> System.out.println("  ! invalid choice");
        }
        return true;
    }

    private void userMenu() {
        System.out.println();
        System.out.println("------- " + session.getCurrentUser().getUsername() + " -------");
        System.out.println("  1. Add expense");
        System.out.println("  2. List all expenses");
        System.out.println("  3. List expenses between dates");
        System.out.println("  4. Update expense");
        System.out.println("  5. Delete expense");
        System.out.println("  6. Show categories");
        System.out.println("  7. Set monthly budget");
        System.out.println("  8. Show monthly report");
        System.out.println(" 10. Spending insights (AI)");
        System.out.println(" 11. Suggest budgets (AI)");
        System.out.println("  9. Logout");
        int choice = io.readInt("choose: ");

        switch (choice) {
            case 1 -> safely(this::doAddExpense);
            case 2 -> safely(this::doListAll);
            case 3 -> safely(this::doListBetween);
            case 4 -> safely(this::doUpdate);
            case 5 -> safely(this::doDelete);
            case 6 -> safely(this::doShowCategories);
            case 7 -> safely(this::doSetBudget);
            case 8 -> safely(this::doMonthlyReport);
            case 10 -> safely(this::doInsights);
            case 11 -> safely(this::doSuggestBudgets);
            case 9 -> {
                session.logout();
                System.out.println("Logged out.");
            }
            default -> System.out.println("  ! invalid choice");
        }
    }

    // -------------------------------------------------------------- actions

    private void doRegister() throws ExpenseTrackerException {
        String username = io.readNonEmpty("Username: ");
        String email    = io.readNonEmpty("Email: ");
        String password = io.readNonEmpty("Password: ");

        User u = userService.register(username, email, password);
        System.out.println("Registered. Your user id is " + u.getUserId());
    }

    private void doLogin() throws ExpenseTrackerException {
        String username = io.readNonEmpty("Username: ");
        String password = io.readNonEmpty("Password: ");
        User u = userService.login(username, password);
        session.login(u);
        System.out.println("Welcome, " + u.getUsername() + ".");
    }

    private void doAddExpense() throws ExpenseTrackerException {
        // Take the description first so the AI has something to work with
        // when the user wants an auto-suggested category.
        String description  = io.readLine("Description (optional): ");
        BigDecimal amount   = io.readMoney("Amount: ");
        LocalDate date      = io.readDate("Date");

        showCategoriesShort();
        String catName = io.readLine("Category name (blank = let AI guess): ");

        Category cat;
        if (catName.isEmpty()) {
            cat = resolveCategoryWithAi(description);
            if (cat == null) {
                // AI declined and the user didn't accept any alternative.
                catName = io.readNonEmpty("Category name: ");
                cat = categoryService.requireByName(catName);
            }
        } else {
            cat = categoryService.requireByName(catName);
        }

        Expense e = expenseService.addExpense(
                session.getCurrentUser().getUserId(),
                cat.getCategoryId(),
                amount,
                description.isEmpty() ? null : description,
                date);

        // Train the classifier on this confirmed pairing for next time.
        if (!description.isEmpty()) {
            aiClient.recordCategorization(description, cat.getCategoryId());
        }

        System.out.println("Saved. Expense id = " + e.getExpenseId());
    }

    /**
     * Ask the AI for a category guess (with a short timeout), show it to the
     * user, and let them accept or override. Returns null if no category was
     * chosen — the caller should then fall back to a plain prompt.
     */
    private Category resolveCategoryWithAi(String description) throws ExpenseTrackerException {
        if (description == null || description.isBlank()) {
            System.out.println("  (need a description for the AI to guess; please type a category)");
            return null;
        }

        Optional<CategorySuggestion> guess;
        try {
            // 500 ms is plenty for the local client; future HTTP impl should
            // still come back in well under a second or it isn't usable here.
            guess = aiClient.suggestCategory(description).get(500, TimeUnit.MILLISECONDS);
        } catch (TimeoutException te) {
            System.out.println("  (AI took too long, type the category yourself)");
            return null;
        } catch (Exception ex) {
            System.out.println("  (AI unavailable: " + ex.getMessage() + ")");
            return null;
        }

        if (guess.isEmpty()) {
            System.out.println("  (AI couldn't make a confident guess)");
            return null;
        }

        CategorySuggestion s = guess.get();
        System.out.printf("  AI suggests: %s  (confidence %.0f%%, %s)%n",
                s.categoryName(), s.confidence() * 100, s.reason());
        String answer = io.readLine("Accept? [Y/n, or type a category name]: ").trim();

        if (answer.isEmpty() || answer.equalsIgnoreCase("y") || answer.equalsIgnoreCase("yes")) {
            return categoryService.requireByName(s.categoryName());
        }
        if (answer.equalsIgnoreCase("n") || answer.equalsIgnoreCase("no")) {
            return null;
        }
        // Anything else is treated as the user typing the actual category name.
        return categoryService.requireByName(answer);
    }

    private void doListAll() throws ExpenseTrackerException {
        List<Expense> list = expenseService.listExpenses(session.getCurrentUser().getUserId());
        printExpenses(list);
    }

    private void doListBetween() throws ExpenseTrackerException {
        LocalDate from = io.readDate("From");
        LocalDate to   = io.readDate("To");
        List<Expense> list = expenseService.listExpensesBetween(
                session.getCurrentUser().getUserId(), from, to);
        printExpenses(list);
    }

    private void doUpdate() throws ExpenseTrackerException {
        int id = io.readInt("Expense id to update: ");

        Expense current = expenseService.getExpense(id, session.getCurrentUser().getUserId())
                .orElse(null);
        if (current == null) {
            System.out.println("  ! no such expense");
            return;
        }
        System.out.println("Current: " + current);

        showCategoriesShort();
        String catName    = io.readNonEmpty("New category name: ");
        Category cat      = categoryService.requireByName(catName);
        BigDecimal amount = io.readMoney("New amount: ");
        String desc       = io.readLine("New description (optional): ");
        LocalDate date    = io.readDate("New date");

        expenseService.updateExpense(
                id,
                session.getCurrentUser().getUserId(),
                cat.getCategoryId(),
                amount,
                desc.isEmpty() ? null : desc,
                date);
        System.out.println("Updated.");
    }

    private void doDelete() throws ExpenseTrackerException {
        int id = io.readInt("Expense id to delete: ");
        expenseService.deleteExpense(id, session.getCurrentUser().getUserId());
        System.out.println("Deleted.");
    }

    private void doShowCategories() throws ExpenseTrackerException {
        for (Category c : categoryService.listAll()) {
            System.out.printf("  %2d  %-14s %s%n",
                    c.getCategoryId(),
                    c.getName(),
                    c.getDescription() == null ? "" : c.getDescription());
        }
    }

    private void doSetBudget() throws ExpenseTrackerException {
        System.out.println("  Leave category blank to set the OVERALL monthly budget.");
        showCategoriesShort();
        String catInput = io.readLine("Category name (blank = overall): ");

        Integer categoryId = null;
        if (!catInput.isEmpty()) {
            Category cat = categoryService.requireByName(catInput);
            categoryId = cat.getCategoryId();
        }

        BigDecimal limit = io.readMoney("Monthly limit: ");
        int month = io.readInt("Month (1-12): ");
        int year  = io.readInt("Year (e.g. 2026): ");

        Budget saved = budgetService.setBudget(
                session.getCurrentUser().getUserId(),
                categoryId, limit, month, year);

        System.out.println("Budget saved: " + saved);
    }

    private void doMonthlyReport() throws ExpenseTrackerException {
        int month = io.readInt("Month (1-12): ");
        int year  = io.readInt("Year (e.g. 2026): ");

        int userId = session.getCurrentUser().getUserId();

        // Single parallel aggregate — the three DAO calls run on the
        // analytics executor instead of one after the other.
        long startNs = System.nanoTime();
        MonthlyReport report = analyticsService.monthlyReport(userId, month, year);
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;

        System.out.printf("%n=== Report for %02d/%d   (built in %d ms) ===%n",
                month, year, elapsedMs);
        System.out.println("Total spent: " + report.getTotal());

        System.out.println();
        System.out.println("By category:");
        if (report.getByCategory().isEmpty()) {
            System.out.println("  (no expenses)");
        } else {
            for (CategorySpend cs : report.getByCategory()) System.out.println("  " + cs);
        }

        System.out.println();
        System.out.println("Budget vs actual:");
        for (BudgetStatus bs : report.getBudgetStatus()) System.out.println("  " + bs);
    }

    private void doInsights() throws ExpenseTrackerException {
        int month = io.readInt("Month (1-12): ");
        int year  = io.readInt("Year (e.g. 2026): ");

        int userId = session.getCurrentUser().getUserId();
        List<Insight> insights = aiClient.generateInsights(userId, month, year);

        System.out.printf("%n--- Insights for %02d/%d ---%n", month, year);
        if (insights.isEmpty()) {
            System.out.println("  (nothing to say yet — add some expenses first)");
            return;
        }
        for (Insight i : insights) {
            System.out.println("  " + prefix(i.severity()) + " " + i.message());
        }
    }

    private static String prefix(Insight.Severity s) {
        return switch (s) {
            case INFO  -> "*";
            case WARN  -> "!";
            case ALERT -> "!!";
        };
    }

    private void doSuggestBudgets() throws ExpenseTrackerException {
        int userId = session.getCurrentUser().getUserId();
        List<BudgetRecommendation> recs = aiClient.recommendBudgets(userId);

        if (recs.isEmpty()) {
            System.out.println("  (no spending history yet — add some expenses first)");
            return;
        }

        int month = io.readInt("Apply for which month? (1-12): ");
        int year  = io.readInt("Year (e.g. 2026): ");

        System.out.println();
        System.out.println("--- Suggested budgets ---");
        int applied = 0, skipped = 0;
        for (BudgetRecommendation r : recs) {
            System.out.printf("  %-14s  limit %s   (%s)%n",
                    r.categoryName(), r.suggestedLimit(), r.reason());
            String ans = io.readLine("    apply? [Y/n]: ").trim();
            if (ans.isEmpty() || ans.equalsIgnoreCase("y") || ans.equalsIgnoreCase("yes")) {
                budgetService.setBudget(userId, r.categoryId(), r.suggestedLimit(), month, year);
                applied++;
            } else {
                skipped++;
            }
        }
        System.out.printf("%nDone. Applied %d, skipped %d.%n", applied, skipped);
    }

    // ------------------------------------------------------------- helpers

    private void showCategoriesShort() throws ExpenseTrackerException {
        StringBuilder sb = new StringBuilder("  Categories: ");
        boolean first = true;
        for (Category c : categoryService.listAll()) {
            if (!first) sb.append(", ");
            sb.append(c.getName());
            first = false;
        }
        System.out.println(sb);
    }

    private void printExpenses(List<Expense> list) {
        if (list.isEmpty()) {
            System.out.println("  (no expenses)");
            return;
        }
        BigDecimal total = BigDecimal.ZERO;
        for (Expense e : list) {
            System.out.println("  " + e);
            total = total.add(e.getAmount());
        }
        System.out.println("  ---------------------------");
        System.out.println("  Total: " + total);
    }

    private void printBanner() {
        System.out.println("===========================================");
        System.out.println("    Smart Expense Tracker  -  Console");
        System.out.println("    AI: " + aiClient.describe());
        System.out.println("===========================================");
    }

    // ---- exception handling boundary ----

    /** Functional interface so we can pass menu actions as lambdas. */
    @FunctionalInterface
    private interface MenuAction {
        void run() throws ExpenseTrackerException;
    }

    /**
     * Runs the given action and converts any of our checked exceptions into
     * a friendly one-line message. Anything unexpected gets its stack trace
     * printed so we (the developers) notice during testing.
     */
    private void safely(MenuAction action) {
        try {
            action.run();
        } catch (ExitRequested ex) {
            throw ex;       // propagate to run() so we exit cleanly
        } catch (ExpenseTrackerException ex) {
            System.out.println("  ! " + ex.getMessage());
        } catch (RuntimeException ex) {
            System.out.println("  ! unexpected error: " + ex.getMessage());
            ex.printStackTrace(System.out);
        }
    }
}

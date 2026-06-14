package com.expensetracker.web;

import com.expensetracker.ai.AiClient;
import com.expensetracker.ai.AiClientFactory;
import com.expensetracker.dao.AnalyticsDAO;
import com.expensetracker.dao.AuditDAO;
import com.expensetracker.dao.BudgetDAO;
import com.expensetracker.dao.CategoryDAO;
import com.expensetracker.dao.ExpenseDAO;
import com.expensetracker.dao.InvestmentDAO;
import com.expensetracker.dao.LedgerEntryDAO;
import com.expensetracker.dao.LoanDAO;
import com.expensetracker.dao.RecurringExpenseDAO;
import com.expensetracker.dao.UserDAO;
import com.expensetracker.dao.impl.AnalyticsDAOImpl;
import com.expensetracker.dao.impl.AuditDAOImpl;
import com.expensetracker.dao.impl.BudgetDAOImpl;
import com.expensetracker.dao.impl.CategoryDAOImpl;
import com.expensetracker.dao.impl.ExpenseDAOImpl;
import com.expensetracker.dao.impl.InvestmentDAOImpl;
import com.expensetracker.dao.impl.LedgerEntryDAOImpl;
import com.expensetracker.dao.impl.LoanDAOImpl;
import com.expensetracker.dao.impl.RecurringExpenseDAOImpl;
import com.expensetracker.dao.impl.UserDAOImpl;
import com.expensetracker.service.AnalyticsService;
import com.expensetracker.service.AuditService;
import com.expensetracker.service.BudgetService;
import com.expensetracker.service.CategoryService;
import com.expensetracker.service.ChatService;
import com.expensetracker.service.EmailService;
import com.expensetracker.service.ExpenseService;
import com.expensetracker.service.GoogleOAuthService;
import com.expensetracker.service.InvestmentService;
import com.expensetracker.service.LedgerService;
import com.expensetracker.service.LoanService;
import com.expensetracker.service.MarketPriceService;
import com.expensetracker.service.NoopEmailService;
import com.expensetracker.service.NotificationService;
import com.expensetracker.service.PasswordResetService;
import com.expensetracker.service.RecurringExpenseService;
import com.expensetracker.service.RecurringScheduler;
import com.expensetracker.service.SmtpEmailService;
import com.expensetracker.service.UserService;
import com.expensetracker.util.AppExecutors;
import com.expensetracker.util.DBConnection;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

/**
 * Application-scoped wiring for the web layer.
 *
 * Fired once when the servlet context starts (server boot) and once when
 * it stops. Builds the DAOs and services exactly like ExpenseTrackerApp's
 * constructor does for the console UI, then stores each service on the
 * ServletContext so any servlet can grab it via Services.of(req).userService().
 *
 * Keeping all wiring here means individual servlets stay tiny and the
 * service layer is reused across both UIs.
 */
@WebListener
public class AppContext implements ServletContextListener {

    public static final String KEY_USER_SVC          = "svc.user";
    public static final String KEY_EXPENSE_SVC       = "svc.expense";
    public static final String KEY_CATEGORY_SVC      = "svc.category";
    public static final String KEY_BUDGET_SVC        = "svc.budget";
    public static final String KEY_ANALYTICS_SVC     = "svc.analytics";
    public static final String KEY_NOTIFICATIONS_SVC = "svc.notifications";
    public static final String KEY_AI_CLIENT         = "svc.ai";
    public static final String KEY_EXECS             = "svc.execs";
    public static final String KEY_RECURRING_SVC     = "svc.recurring";
    public static final String KEY_RECURRING_SCHED   = "svc.recurringScheduler";
    public static final String KEY_AUDIT_SVC         = "svc.audit";
    public static final String KEY_RESET_SVC         = "svc.passwordReset";
    public static final String KEY_LEDGER_SVC        = "svc.ledger";
    public static final String KEY_LOAN_SVC          = "svc.loan";
    public static final String KEY_INVESTMENT_SVC    = "svc.investment";
    public static final String KEY_MARKET_PRICE_SVC  = "svc.marketPrice";
    public static final String KEY_CHAT_SVC          = "svc.chat";
        public static final String KEY_EMAIL_SVC         = "svc.email";
        public static final String KEY_GOOGLE_OAUTH_SVC  = "svc.googleOAuth";
    @Override
    public void contextInitialized(ServletContextEvent sce) {
        ServletContext ctx = sce.getServletContext();
        ctx.log("[app] wiring services...");

        UserDAO userDAO                   = new UserDAOImpl();
        ExpenseDAO expenseDAO             = new ExpenseDAOImpl();
        CategoryDAO categoryDAO           = new CategoryDAOImpl();
        BudgetDAO budgetDAO               = new BudgetDAOImpl();
        AnalyticsDAO analyticsDAO         = new AnalyticsDAOImpl();
        RecurringExpenseDAO recurringDAO  = new RecurringExpenseDAOImpl();
        AuditDAO auditDAO                 = new AuditDAOImpl();
        LedgerEntryDAO ledgerDAO          = new LedgerEntryDAOImpl();
        LoanDAO loanDAO                   = new LoanDAOImpl();
        InvestmentDAO investmentDAO       = new InvestmentDAOImpl();

        AppExecutors execs = new AppExecutors();

        CategoryService categoryService   = new CategoryService(categoryDAO);
        BudgetService   budgetService     = new BudgetService(budgetDAO);
        AnalyticsService analyticsService = new AnalyticsService(
                analyticsDAO, budgetDAO, execs.analytics());
        NotificationService notifications = new NotificationService(analyticsService);
        ExpenseService  expenseService    = new ExpenseService(expenseDAO, notifications, categoryService);
        UserService     userService       = new UserService(userDAO);
        AiClient        aiClient          = AiClientFactory.build(
                expenseDAO, analyticsDAO, categoryService, execs.analytics());
        RecurringExpenseService recurringService =
                new RecurringExpenseService(recurringDAO, expenseDAO, notifications);
        RecurringScheduler recurringScheduler = new RecurringScheduler(recurringService);
        recurringScheduler.start();

        AuditService auditService = new AuditService(auditDAO);
        PasswordResetService passwordResetService = new PasswordResetService(userService);
        GoogleOAuthService googleOAuthService = new GoogleOAuthService();
                EmailService emailService;
                try {
                        emailService = new SmtpEmailService();
                        ctx.log("[app] SMTP email enabled");
                } catch (Exception ex) {
                        emailService = new NoopEmailService();
                        ctx.log("[app] SMTP email disabled: " + ex.getMessage());
                }
        LedgerService  ledgerService = new LedgerService(ledgerDAO);
        LoanService    loanService    = new LoanService(loanDAO);
        MarketPriceService marketPriceService = new MarketPriceService();
        InvestmentService investmentService = new InvestmentService(investmentDAO, marketPriceService);
        ChatService chatService = new ChatService(
                expenseService, analyticsService, loanService, ledgerService, investmentService);

        ctx.setAttribute(KEY_USER_SVC,          userService);
        ctx.setAttribute(KEY_EXPENSE_SVC,       expenseService);
        ctx.setAttribute(KEY_CATEGORY_SVC,      categoryService);
        ctx.setAttribute(KEY_BUDGET_SVC,        budgetService);
        ctx.setAttribute(KEY_ANALYTICS_SVC,     analyticsService);
        ctx.setAttribute(KEY_NOTIFICATIONS_SVC, notifications);
        ctx.setAttribute(KEY_AI_CLIENT,         aiClient);
        ctx.setAttribute(KEY_EXECS,             execs);
        ctx.setAttribute(KEY_RECURRING_SVC,     recurringService);
        ctx.setAttribute(KEY_RECURRING_SCHED,   recurringScheduler);
        ctx.setAttribute(KEY_AUDIT_SVC,         auditService);
        ctx.setAttribute(KEY_RESET_SVC,         passwordResetService);
        ctx.setAttribute(KEY_LEDGER_SVC,        ledgerService);
        ctx.setAttribute(KEY_LOAN_SVC,          loanService);
        ctx.setAttribute(KEY_INVESTMENT_SVC,    investmentService);
        ctx.setAttribute(KEY_MARKET_PRICE_SVC,  marketPriceService);
        ctx.setAttribute(KEY_CHAT_SVC,          chatService);
        ctx.setAttribute(KEY_EMAIL_SVC,         emailService);
        ctx.setAttribute(KEY_GOOGLE_OAUTH_SVC,  googleOAuthService);

        ctx.log("[app] services ready (AI: " + aiClient.describe() + ")");
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        ServletContext ctx = sce.getServletContext();
        ctx.log("[app] shutting down services...");

        NotificationService notifications = (NotificationService) ctx.getAttribute(KEY_NOTIFICATIONS_SVC);
        AppExecutors execs                = (AppExecutors)        ctx.getAttribute(KEY_EXECS);
        RecurringScheduler recurring      = (RecurringScheduler)  ctx.getAttribute(KEY_RECURRING_SCHED);

        // Same order as ExpenseTrackerApp.run()'s finally block:
        //   0) stop the scheduler so it can't fire a new tick mid-shutdown
        //   1) drain alerts so workers finish their work
        //   2) stop the executor pool
        //   3) close Hikari last
        if (recurring != null)     recurring.shutdown();
        if (notifications != null) notifications.shutdown();
        if (execs != null)         execs.shutdown();
        DBConnection.shutdown();
    }
}

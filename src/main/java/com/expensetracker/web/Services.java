package com.expensetracker.web;

import com.expensetracker.ai.AiClient;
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
import com.expensetracker.service.PasswordResetService;
import com.expensetracker.service.RecurringExpenseService;
import com.expensetracker.service.RecurringScheduler;
import com.expensetracker.service.UserService;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Typed accessor for services previously stashed on the ServletContext
 * by {@link AppContext}. Avoids littering servlets with casts and string keys.
 */
public final class Services {

    private final ServletContext ctx;

    private Services(ServletContext ctx) {
        this.ctx = ctx;
    }

    public static Services of(HttpServletRequest req) {
        return new Services(req.getServletContext());
    }

    public UserService      userService()       { return (UserService)      ctx.getAttribute(AppContext.KEY_USER_SVC); }
    public ExpenseService   expenseService()    { return (ExpenseService)   ctx.getAttribute(AppContext.KEY_EXPENSE_SVC); }
    public CategoryService  categoryService()   { return (CategoryService)  ctx.getAttribute(AppContext.KEY_CATEGORY_SVC); }
    public BudgetService    budgetService()     { return (BudgetService)    ctx.getAttribute(AppContext.KEY_BUDGET_SVC); }
    public AnalyticsService analyticsService()  { return (AnalyticsService) ctx.getAttribute(AppContext.KEY_ANALYTICS_SVC); }
    public AiClient         aiClient()          { return (AiClient)         ctx.getAttribute(AppContext.KEY_AI_CLIENT); }
    public RecurringExpenseService recurringService() { return (RecurringExpenseService) ctx.getAttribute(AppContext.KEY_RECURRING_SVC); }
    public RecurringScheduler recurringScheduler()    { return (RecurringScheduler)      ctx.getAttribute(AppContext.KEY_RECURRING_SCHED); }
    public AuditService     auditService()      { return (AuditService)     ctx.getAttribute(AppContext.KEY_AUDIT_SVC); }
    public PasswordResetService passwordResetService() { return (PasswordResetService) ctx.getAttribute(AppContext.KEY_RESET_SVC); }
    public LedgerService    ledgerService()     { return (LedgerService)    ctx.getAttribute(AppContext.KEY_LEDGER_SVC); }
    public LoanService      loanService()       { return (LoanService)      ctx.getAttribute(AppContext.KEY_LOAN_SVC); }
    public InvestmentService investmentService(){ return (InvestmentService)ctx.getAttribute(AppContext.KEY_INVESTMENT_SVC); }
    public MarketPriceService marketPriceService(){ return (MarketPriceService)ctx.getAttribute(AppContext.KEY_MARKET_PRICE_SVC); }
    public ChatService      chatService()       { return (ChatService)      ctx.getAttribute(AppContext.KEY_CHAT_SVC); }
    public EmailService     emailService()      { return (EmailService)     ctx.getAttribute(AppContext.KEY_EMAIL_SVC); }
    public GoogleOAuthService googleOAuthService() { return (GoogleOAuthService) ctx.getAttribute(AppContext.KEY_GOOGLE_OAUTH_SVC); }
}

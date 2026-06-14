package com.expensetracker.web;

import com.expensetracker.model.Budget;
import com.expensetracker.model.Category;
import com.expensetracker.model.User;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Budgets page.
 *
 *   GET  /budgets               -> list current month's budgets (and a form)
 *   GET  /budgets?month=&year=  -> view a specific month
 *   POST /budgets               -> set/replace a budget
 *
 * "Setting" a budget is upsert semantics: BudgetService.setBudget deletes
 * any existing row for (user, category, month, year) and inserts the new
 * one inside a single transaction, so there's no in-between state where
 * the budget is missing.
 */
@WebServlet("/budgets")
public class BudgetsServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        LocalDate today = LocalDate.now();
        int month = parseIntOr(req.getParameter("month"), today.getMonthValue());
        int year  = parseIntOr(req.getParameter("year"),  today.getYear());

        User u = currentUser(req);
        Services s = services(req);

        safely(req, resp, () -> {
            List<Category> cats     = s.categoryService().listAll();
            List<Budget>   budgets  = s.budgetService().listForMonth(u.getUserId(), month, year);
            req.setAttribute("categories", cats);
            req.setAttribute("budgets", budgets);
        });

        req.setAttribute("month", month);
        req.setAttribute("year", year);
        req.setAttribute("flash", WebSession.consumeFlash(req));
        render(req, resp, "budgets");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        User u = currentUser(req);
        Services s = services(req);

        // categoryId may legitimately be blank -> "Overall" budget.
        String catRaw   = trim(req.getParameter("categoryId"));
        Integer catId   = catRaw.isEmpty() ? null : parseIntOrNull(catRaw);
        String limitStr = trim(req.getParameter("monthlyLimit"));
        int month       = parseIntOr(req.getParameter("month"), LocalDate.now().getMonthValue());
        int year        = parseIntOr(req.getParameter("year"),  LocalDate.now().getYear());

        safely(req, resp, () -> {
            BigDecimal limit;
            try {
                limit = new BigDecimal(limitStr);
            } catch (NumberFormatException ex) {
                throw new com.expensetracker.exception.InvalidInputException(
                        "Monthly limit must be a number");
            }
            s.budgetService().setBudget(u.getUserId(), catId, limit, month, year);
            WebSession.flash(req, "Budget saved.");
        });

        if (req.getAttribute("error") != null) {
            // Keep the error visible and re-render the page so the user can fix it.
            WebSession.flash(req, "Could not save budget: " + req.getAttribute("error"));
        }

        // Always come back to the same month so the user sees the updated row.
        resp.sendRedirect(req.getContextPath() + "/budgets?month=" + month + "&year=" + year);
    }

    private static int parseIntOr(String s, int fallback) {
        if (s == null || s.isEmpty()) return fallback;
        try { return Integer.parseInt(s); } catch (NumberFormatException ex) { return fallback; }
    }

    private static Integer parseIntOrNull(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException ex) { return null; }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}

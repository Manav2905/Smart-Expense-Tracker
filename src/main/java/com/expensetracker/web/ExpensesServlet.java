package com.expensetracker.web;

import com.expensetracker.ai.CategorySuggestion;
import com.expensetracker.dao.ExpenseFilter;
import com.expensetracker.model.Expense;
import com.expensetracker.model.User;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.PrintWriter;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Handles the expense list page and a couple of side actions on it.
 *
 * GET  /expenses            -> list all of the current user's expenses
 * POST /expenses?action=delete&id=NN  -> remove an expense
 * GET  /expenses/suggest?description=... -> JSON-ish suggestion (used by the
 *                                            add-expense form's "Suggest"
 *                                            button via fetch())
 *
 * The /suggest endpoint is GET because it has no side effects, and it
 * returns plain text JSON so the JS on the add-expense page stays tiny.
 */
@WebServlet({"/expenses", "/expenses/suggest"})
public class ExpensesServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        if (req.getServletPath().equals("/expenses/suggest")) {
            handleSuggest(req, resp);
            return;
        }

        User u = currentUser(req);
        Services s = services(req);

        // Parse the filter querystring up front so we can both run the search
        // AND echo every value back to the JSP (so the filter form stays
        // populated, the URL is shareable, and the back button works).
        ExpenseFilter filter = parseFilter(req);

        safely(req, resp, () -> {
            List<Expense> expenses = s.expenseService()
                    .searchExpenses(u.getUserId(), filter);
            BigDecimal total = expenses.stream()
                    .map(Expense::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            req.setAttribute("expenses", expenses);
            req.setAttribute("total", total);
            req.setAttribute("categories", s.categoryService().listAll());
        });

        // Echo filter values back as plain strings so the JSP doesn't need to
        // know about ExpenseFilter or null handling.
        req.setAttribute("f_from",        nullToEmpty(req.getParameter("from")));
        req.setAttribute("f_to",          nullToEmpty(req.getParameter("to")));
        req.setAttribute("f_categoryId",  nullToEmpty(req.getParameter("categoryId")));
        req.setAttribute("f_minAmount",   nullToEmpty(req.getParameter("minAmount")));
        req.setAttribute("f_maxAmount",   nullToEmpty(req.getParameter("maxAmount")));
        req.setAttribute("f_text",        nullToEmpty(req.getParameter("q")));
        req.setAttribute("filterActive",  !filter.isEmpty());

        req.setAttribute("flash", WebSession.consumeFlash(req));
        render(req, resp, "expenses");
    }

    /** Reads filter values from the query string. Empty/blank inputs become null. */
    private static ExpenseFilter parseFilter(HttpServletRequest req) {
        return new ExpenseFilter(
                parseDate(req.getParameter("from")),
                parseDate(req.getParameter("to")),
                parseInt(req.getParameter("categoryId")),
                parseDecimal(req.getParameter("minAmount")),
                parseDecimal(req.getParameter("maxAmount")),
                blankToNull(req.getParameter("q"))
        );
    }

    private static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try { return LocalDate.parse(s.trim()); }
        catch (DateTimeParseException ex) { return null; }
    }

    private static Integer parseInt(String s) {
        if (s == null || s.isBlank()) return null;
        try { return Integer.valueOf(s.trim()); }
        catch (NumberFormatException ex) { return null; }
    }

    private static BigDecimal parseDecimal(String s) {
        if (s == null || s.isBlank()) return null;
        try { return new BigDecimal(s.trim()); }
        catch (NumberFormatException ex) { return null; }
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        String action = req.getParameter("action");
        if (!"delete".equals(action)) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Unknown action");
            return;
        }

        int id;
        try {
            id = Integer.parseInt(req.getParameter("id"));
        } catch (NumberFormatException ex) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Bad id");
            return;
        }

        User u = currentUser(req);
        Services s = services(req);
        safely(req, resp, () -> s.expenseService().deleteExpense(id, u.getUserId()));

        if (req.getAttribute("error") != null) {
            WebSession.flash(req, "Could not delete: " + req.getAttribute("error"));
        } else {
            WebSession.flash(req, "Expense deleted.");
        }
        resp.sendRedirect(req.getContextPath() + "/expenses");
    }

    /**
     * Tiny JSON response: { "category": "Food", "confidence": 0.9, "reason": "..." }
     * or an empty object if the AI has no guess.
     *
     * We hand-build the JSON to avoid pulling in a serializer for one endpoint.
     * Description is forwarded verbatim; we escape only the response side.
     */
    private void handleSuggest(HttpServletRequest req, HttpServletResponse resp)
            throws IOException {

        String desc = req.getParameter("description");
        resp.setContentType("application/json;charset=UTF-8");
        // Suggestions are cheap and per-request; no caching.
        resp.setHeader("Cache-Control", "no-store");

        if (desc == null || desc.isBlank()) {
            resp.getWriter().write("{}");
            return;
        }

        Services s = services(req);
        try {
            Optional<CategorySuggestion> guess = s.aiClient()
                    .suggestCategory(desc.trim())
                    .get(800, TimeUnit.MILLISECONDS);

            try (PrintWriter w = resp.getWriter()) {
                if (guess.isEmpty()) {
                    w.write("{}");
                    return;
                }
                CategorySuggestion cs = guess.get();
                w.write("{\"category\":\"" + escape(cs.categoryName())
                        + "\",\"confidence\":" + cs.confidence()
                        + ",\"reason\":\"" + escape(cs.reason()) + "\"}");
            }
        } catch (TimeoutException te) {
            resp.getWriter().write("{}");
        } catch (Exception e) {
            // Don't leak stack traces to the page.
            resp.getWriter().write("{}");
        }
    }

    private static String escape(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': b.append("\\\\"); break;
                case '"':  b.append("\\\""); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
            }
        }
        return b.toString();
    }
}

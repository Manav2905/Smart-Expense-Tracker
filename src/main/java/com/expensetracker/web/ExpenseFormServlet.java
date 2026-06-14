package com.expensetracker.web;

import com.expensetracker.model.Category;
import com.expensetracker.model.Expense;
import com.expensetracker.model.RecurringExpense.Cadence;
import com.expensetracker.model.User;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;

/**
 * One servlet, three URLs:
 *
 *   GET  /expenses/new        -> empty form
 *   POST /expenses/new        -> create
 *   GET  /expenses/edit?id=N  -> form pre-filled with existing values
 *   POST /expenses/edit?id=N  -> update
 *
 * Both paths render the same JSP (expense_form.jsp); the form posts back
 * to the URL that displayed it.
 */
@WebServlet({"/expenses/new", "/expenses/edit"})
public class ExpenseFormServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        boolean isEdit = req.getServletPath().equals("/expenses/edit");
        User u = currentUser(req);
        Services s = services(req);

        safely(req, resp, () -> {
            List<Category> cats = s.categoryService().listAll();
            req.setAttribute("categories", cats);

            if (isEdit) {
                int id = parseId(req);
                Optional<Expense> ex = s.expenseService().getExpense(id, u.getUserId());
                if (ex.isEmpty()) {
                    throw new com.expensetracker.exception.InvalidInputException(
                            "Expense not found");
                }
                Expense e = ex.get();
                req.setAttribute("expense", e);
                req.setAttribute("description", e.getDescription());
                req.setAttribute("amount", e.getAmount().toPlainString());
                req.setAttribute("expenseDate", e.getExpenseDate().toString());
                req.setAttribute("categoryId", e.getCategoryId());
            } else {
                req.setAttribute("expenseDate", LocalDate.now().toString());
            }
        });

        req.setAttribute("isEdit", isEdit);
        render(req, resp, "expense_form");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        boolean isEdit = req.getServletPath().equals("/expenses/edit");
        User u = currentUser(req);
        Services s = services(req);

        String description = trim(req.getParameter("description"));
        String amountStr   = trim(req.getParameter("amount"));
        String dateStr     = trim(req.getParameter("expenseDate"));
        String catStr      = trim(req.getParameter("categoryId"));
        String recurFlag   = trim(req.getParameter("recurring"));
        String cadenceStr  = trim(req.getParameter("cadence"));
        String firstDueStr = trim(req.getParameter("firstDue"));
        boolean wantRecurring = !isEdit && "on".equalsIgnoreCase(recurFlag);

        // Pre-populate the form attributes so we re-render with what was typed
        // if anything fails validation.
        req.setAttribute("description", description);
        req.setAttribute("amount", amountStr);
        req.setAttribute("expenseDate", dateStr);
        req.setAttribute("categoryId", parseIntOrNull(catStr));
        req.setAttribute("recurring",  wantRecurring ? "on" : "");
        req.setAttribute("cadence",    cadenceStr);
        req.setAttribute("firstDue",   firstDueStr);

        safely(req, resp, () -> {
            BigDecimal amount = parseAmount(amountStr);
            LocalDate date    = parseDate(dateStr);
            int categoryId    = requireInt(catStr, "Category is required");

            if (isEdit) {
                int id = parseId(req);
                s.expenseService().updateExpense(
                        id, u.getUserId(), categoryId, amount, description, date);
                WebSession.flash(req, "Expense updated.");
            } else if (wantRecurring) {
                Cadence cadence  = parseCadence(cadenceStr);
                LocalDate first  = firstDueStr.isEmpty() ? date : parseDate(firstDueStr);
                s.recurringService().create(
                        u.getUserId(), categoryId, amount,
                        description.isEmpty() ? null : description,
                        cadence, first);
                s.aiClient().recordCategorization(description, categoryId);
                WebSession.flash(req,
                        "Recurring expense saved. The first one will be added on "
                                + first + ".");
            } else {
                s.expenseService().addExpense(
                        u.getUserId(), categoryId, amount, description, date);
                // Let the AI learn from confirmed categorizations.
                s.aiClient().recordCategorization(description, categoryId);
                WebSession.flash(req, "Expense added.");
            }
        });

        if (req.getAttribute("error") != null) {
            safely(req, resp, () ->
                    req.setAttribute("categories", s.categoryService().listAll()));
            req.setAttribute("isEdit", isEdit);
            render(req, resp, "expense_form");
            return;
        }

        resp.sendRedirect(req.getContextPath() + "/expenses");
    }

    // --- parsing helpers -------------------------------------------------

    private int parseId(HttpServletRequest req)
            throws com.expensetracker.exception.InvalidInputException {
        try {
            return Integer.parseInt(req.getParameter("id"));
        } catch (NumberFormatException ex) {
            throw new com.expensetracker.exception.InvalidInputException(
                    "Missing or invalid expense id");
        }
    }

    private BigDecimal parseAmount(String s)
            throws com.expensetracker.exception.InvalidInputException {
        if (s == null || s.isEmpty()) {
            throw new com.expensetracker.exception.InvalidInputException(
                    "Amount is required");
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException ex) {
            throw new com.expensetracker.exception.InvalidInputException(
                    "Amount must be a number");
        }
    }

    private LocalDate parseDate(String s)
            throws com.expensetracker.exception.InvalidInputException {
        if (s == null || s.isEmpty()) {
            throw new com.expensetracker.exception.InvalidInputException(
                    "Date is required");
        }
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException ex) {
            throw new com.expensetracker.exception.InvalidInputException(
                    "Date must be in YYYY-MM-DD format");
        }
    }

    private Cadence parseCadence(String s)
            throws com.expensetracker.exception.InvalidInputException {
        if (s == null || s.isEmpty()) {
            throw new com.expensetracker.exception.InvalidInputException(
                    "Please pick how often this expense repeats");
        }
        try {
            return Cadence.valueOf(s);
        } catch (IllegalArgumentException ex) {
            throw new com.expensetracker.exception.InvalidInputException(
                    "Cadence must be Daily, Weekly or Monthly");
        }
    }

    private int requireInt(String s, String message)
            throws com.expensetracker.exception.InvalidInputException {
        if (s == null || s.isEmpty()) {
            throw new com.expensetracker.exception.InvalidInputException(message);
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ex) {
            throw new com.expensetracker.exception.InvalidInputException(message);
        }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static Integer parseIntOrNull(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}

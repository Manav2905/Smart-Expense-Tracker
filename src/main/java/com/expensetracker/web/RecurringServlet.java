package com.expensetracker.web;

import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.Category;
import com.expensetracker.model.RecurringExpense;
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

/**
 * Recurring expenses page.
 *
 *   GET  /recurring         -> list this user's rules + a "create" form
 *   POST /recurring         -> create a new rule
 *   POST /recurring/delete  -> delete a rule
 */
@WebServlet({"/recurring", "/recurring/delete", "/recurring/run"})
public class RecurringServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        User u = currentUser(req);
        Services s = services(req);

        safely(req, resp, () -> {
            List<RecurringExpense> rules = s.recurringService().listForUser(u.getUserId());
            List<Category> categories    = s.categoryService().listAll();
            req.setAttribute("rules", rules);
            req.setAttribute("categories", categories);
        });
        req.setAttribute("today", LocalDate.now().toString());
        req.setAttribute("cadences", Cadence.values());
        req.setAttribute("flash", WebSession.consumeFlash(req));
        render(req, resp, "recurring");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        String path = req.getRequestURI().substring(req.getContextPath().length());
        if (path.endsWith("/delete")) {
            handleDelete(req, resp);
            return;
        }
        if (path.endsWith("/run")) {
            handleRunNow(req, resp);
            return;
        }
        doCreate(req, resp);
    }

    private void doCreate(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        User u = currentUser(req);
        Services s = services(req);

        String catStr  = trim(req.getParameter("categoryId"));
        String amtStr  = trim(req.getParameter("amount"));
        String desc    = trim(req.getParameter("description"));
        String cadStr  = trim(req.getParameter("cadence"));
        String dueStr  = trim(req.getParameter("firstDue"));

        safely(req, resp, () -> {
            int catId;
            BigDecimal amount;
            Cadence cadence;
            LocalDate firstDue;
            try {
                catId    = Integer.parseInt(catStr);
                amount   = new BigDecimal(amtStr);
                cadence  = Cadence.valueOf(cadStr);
                firstDue = LocalDate.parse(dueStr);
            } catch (DateTimeParseException | IllegalArgumentException ex) {
                throw new InvalidInputException(
                        "Please fill in category, amount, cadence and a valid first-due date.");
            }
            s.recurringService().create(u.getUserId(), catId, amount,
                    desc.isEmpty() ? null : desc, cadence, firstDue);
            WebSession.flash(req, "Recurring rule saved.");
        });

        resp.sendRedirect(req.getContextPath() + "/recurring");
    }

    private void handleDelete(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        User u = currentUser(req);
        Services s = services(req);
        String idStr = trim(req.getParameter("recurringId"));

        safely(req, resp, () -> {
            int id;
            try {
                id = Integer.parseInt(idStr);
            } catch (NumberFormatException ex) {
                throw new InvalidInputException("Invalid recurring rule id");
            }
            s.recurringService().delete(id, u.getUserId());
            WebSession.flash(req, "Recurring rule deleted.");
        });

        resp.sendRedirect(req.getContextPath() + "/recurring");
    }

    private void handleRunNow(HttpServletRequest req, HttpServletResponse resp)
            throws IOException {
        // Force-tick the scheduler. Useful to (a) see the result of a brand-new
        // rule immediately without waiting an hour, and (b) catch up after the
        // server has been offline.
        int processed = services(req).recurringScheduler().tickNow();
        WebSession.flash(req, "Scheduler ran. " + processed + " rule(s) processed.");
        resp.sendRedirect(req.getContextPath() + "/recurring");
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}

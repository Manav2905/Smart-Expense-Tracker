package com.expensetracker.web;

import com.expensetracker.model.MonthlyReport;
import com.expensetracker.model.User;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.LocalDate;

/**
 * Monthly report: total spend, per-category breakdown, and budget-vs-actual
 * with a simple progress bar.
 *
 *   GET /report                  -> current month
 *   GET /report?month=N&year=YYYY
 */
@WebServlet("/report")
public class ReportServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        LocalDate today = LocalDate.now();
        int month = parseIntOr(req.getParameter("month"), today.getMonthValue());
        int year  = parseIntOr(req.getParameter("year"),  today.getYear());

        User u = currentUser(req);
        Services s = services(req);

        safely(req, resp, () -> {
            MonthlyReport report = s.analyticsService()
                    .monthlyReport(u.getUserId(), month, year);
            req.setAttribute("report", report);
        });

        req.setAttribute("month", month);
        req.setAttribute("year", year);
        render(req, resp, "report");
    }

    private static int parseIntOr(String s, int fallback) {
        if (s == null || s.isEmpty()) return fallback;
        try { return Integer.parseInt(s); } catch (NumberFormatException ex) { return fallback; }
    }
}

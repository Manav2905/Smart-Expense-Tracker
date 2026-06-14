package com.expensetracker.web;

import com.expensetracker.dao.ExpenseFilter;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.Expense;
import com.expensetracker.model.User;
import com.expensetracker.service.CsvImportResult;
import com.expensetracker.util.Csv;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * CSV export and import for the current user's expenses.
 *
 * GET  /expenses/export.csv [filter querystring same as /expenses]
 *     -> streams text/csv as an attachment.
 *
 * POST /expenses/import  (multipart/form-data, field "file")
 *     -> bulk-load. CSRF token must travel in the QUERY STRING for this
 *        endpoint because CsrfFilter calls getParameter() before the
 *        multipart body has been parsed (the form-field path needs the
 *        servlet container to have already split the parts).
 *
 * Why a separate servlet from ExpensesServlet:
 *     a) Different content type (binary stream vs HTML).
 *     b) @MultipartConfig on this class only - no need to give the rest
 *        of the app the larger upload buffers.
 */
@WebServlet({"/expenses/export.csv", "/expenses/import"})
@MultipartConfig(
        fileSizeThreshold = 256 * 1024,        // keep small uploads in memory
        maxFileSize       = 5 * 1024 * 1024,   // 5 MB hard cap per file
        maxRequestSize    = 6 * 1024 * 1024
)
public class CsvServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        if (!req.getServletPath().equals("/expenses/export.csv")) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        User u = currentUser(req);
        Services s = services(req);
        ExpenseFilter filter = parseFilter(req);

        List<Expense> expenses;
        try {
            expenses = s.expenseService().searchExpenses(u.getUserId(), filter);
        } catch (InvalidInputException | DatabaseException ex) {
            // Honour the filter validation rules; on bad input, redirect back
            // to the list page so the user sees the friendly message.
            WebSession.flash(req, "Could not export: " + ex.getMessage());
            resp.sendRedirect(req.getContextPath() + "/expenses");
            return;
        }

        String filename = "expenses-" + LocalDate.now() + ".csv";
        resp.setContentType("text/csv; charset=utf-8");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");

        try (PrintWriter w = resp.getWriter()) {
            w.print("date,category,amount,description\r\n");
            for (Expense e : expenses) {
                w.print(e.getExpenseDate());          // ISO yyyy-mm-dd
                w.print(',');
                w.print(Csv.escape(e.getCategoryName()));
                w.print(',');
                w.print(e.getAmount().toPlainString());
                w.print(',');
                w.print(Csv.escape(e.getDescription()));
                w.print("\r\n");
            }
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        if (!req.getServletPath().equals("/expenses/import")) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        User u = currentUser(req);
        Services s = services(req);

        Part filePart;
        try {
            filePart = req.getPart("file");
        } catch (ServletException | IOException ex) {
            WebSession.flash(req, "Upload failed: " + ex.getMessage());
            resp.sendRedirect(req.getContextPath() + "/expenses");
            return;
        }
        if (filePart == null || filePart.getSize() == 0) {
            WebSession.flash(req, "Please choose a CSV file to import.");
            resp.sendRedirect(req.getContextPath() + "/expenses");
            return;
        }

        CsvImportResult result;
        try (Reader r = new InputStreamReader(filePart.getInputStream(), StandardCharsets.UTF_8)) {
            result = s.expenseService().importCsv(u.getUserId(), r);
        } catch (DatabaseException ex) {
            WebSession.flash(req, "Import failed: " + ex.getMessage());
            resp.sendRedirect(req.getContextPath() + "/expenses");
            return;
        }

        StringBuilder msg = new StringBuilder();
        msg.append("Imported ").append(result.inserted()).append(" expense(s)");
        if (result.hasErrors()) {
            msg.append("; ").append(result.errors().size()).append(" row(s) skipped: ");
            int shown = 0;
            for (CsvImportResult.RowError e : result.errors()) {
                if (shown++ > 0) msg.append(" | ");
                if (shown > 5) { msg.append("..."); break; }
                msg.append("line ").append(e.line()).append(": ").append(e.reason());
            }
        }
        WebSession.flash(req, msg.toString());
        resp.sendRedirect(req.getContextPath() + "/expenses");
    }

    // ----- mirror ExpensesServlet.parseFilter so /export honours the same UI -----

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
}

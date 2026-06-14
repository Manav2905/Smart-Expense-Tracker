package com.expensetracker.web;

import com.expensetracker.dao.LedgerFilter;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.LedgerEntry;
import com.expensetracker.model.LedgerEntry.Direction;
import com.expensetracker.model.LedgerEntry.Status;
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
 * People Ledger pages.
 *
 *   GET  /ledger            -> list + summary + filter form
 *   GET  /ledger/new        -> blank add form
 *   GET  /ledger/edit       -> edit form pre-filled (?id=)
 *   POST /ledger/save       -> create or update (id present = update)
 *   POST /ledger/delete     -> delete by id
 *   POST /ledger/settle     -> mark settled / reopen (action=settle|reopen)
 */
@WebServlet({"/ledger", "/ledger/new", "/ledger/edit",
             "/ledger/save", "/ledger/delete", "/ledger/settle"})
public class LedgerServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        String path = req.getRequestURI().substring(req.getContextPath().length());
        switch (path) {
            case "/ledger/new"  -> showForm(req, resp, null);
            case "/ledger/edit" -> showEditForm(req, resp);
            default              -> showList(req, resp);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        String path = req.getRequestURI().substring(req.getContextPath().length());
        switch (path) {
            case "/ledger/save"    -> doSave(req, resp);
            case "/ledger/delete"  -> doDeleteEntry(req, resp);
            case "/ledger/settle"  -> doSettle(req, resp);
            default -> resp.sendRedirect(req.getContextPath() + "/ledger");
        }
    }

    // ============================================================ LIST + FILTER

    private void showList(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        User u = currentUser(req);
        Services s = services(req);
        LedgerFilter filter = readFilter(req);

        safely(req, resp, () -> {
            List<LedgerEntry> entries = s.ledgerService().list(u.getUserId(), filter);
            req.setAttribute("entries", entries);
            req.setAttribute("summary", s.ledgerService().summary(u.getUserId()));
        });

        req.setAttribute("filter",     filter);
        req.setAttribute("directions", Direction.values());
        req.setAttribute("statuses",   Status.values());
        req.setAttribute("flash",      WebSession.consumeFlash(req));
        render(req, resp, "ledger");
    }

    private LedgerFilter readFilter(HttpServletRequest req) {
        LedgerFilter f = new LedgerFilter();
        String dir    = trim(req.getParameter("direction"));
        String stat   = trim(req.getParameter("status"));
        String since  = trim(req.getParameter("happenedSince"));
        String dueBy  = trim(req.getParameter("dueBy"));
        String pers   = trim(req.getParameter("person"));
        String srch   = trim(req.getParameter("search"));

        try { if (!dir.isEmpty())   f.setDirection(Direction.valueOf(dir)); } catch (IllegalArgumentException ignored) {}
        try { if (!stat.isEmpty())  f.setStatus(Status.valueOf(stat));      } catch (IllegalArgumentException ignored) {}
        try { if (!since.isEmpty()) f.setHappenedSince(LocalDate.parse(since)); } catch (DateTimeParseException ignored) {}
        try { if (!dueBy.isEmpty()) f.setDueBy(LocalDate.parse(dueBy));     } catch (DateTimeParseException ignored) {}
        f.setPerson(pers);
        f.setSearch(srch);
        return f;
    }

    // ================================================================ FORM

    private void showForm(HttpServletRequest req, HttpServletResponse resp,
                          LedgerEntry prefill) throws ServletException, IOException {

        req.setAttribute("entry",      prefill);
        req.setAttribute("directions", Direction.values());
        req.setAttribute("today",      LocalDate.now().toString());
        req.setAttribute("flash",      WebSession.consumeFlash(req));
        render(req, resp, "ledger_form");
    }

    private void showEditForm(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        User u = currentUser(req);
        Services s = services(req);
        int id;
        try {
            id = Integer.parseInt(trim(req.getParameter("id")));
        } catch (NumberFormatException ex) {
            resp.sendRedirect(req.getContextPath() + "/ledger");
            return;
        }

        Optional<LedgerEntry> existing;
        try {
            existing = s.ledgerService().findById(u.getUserId(), id);
        } catch (Exception ex) {
            req.setAttribute("error", "Could not load entry: " + ex.getMessage());
            showForm(req, resp, null);
            return;
        }
        if (existing.isEmpty()) {
            WebSession.flash(req, "That ledger entry was not found.");
            resp.sendRedirect(req.getContextPath() + "/ledger");
            return;
        }
        showForm(req, resp, existing.get());
    }

    // ================================================================ SAVE

    private void doSave(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        User u = currentUser(req);
        Services s = services(req);

        String idStr     = trim(req.getParameter("ledgerId"));
        String person    = trim(req.getParameter("personName"));
        String amtStr    = trim(req.getParameter("amount"));
        String dirStr    = trim(req.getParameter("direction"));
        String dateStr   = trim(req.getParameter("txnDate"));
        String dueStr    = trim(req.getParameter("dueDate"));
        String note      = req.getParameter("note");   // may contain whitespace meaningfully

        final boolean[] ok = { false };
        safely(req, resp, () -> {
            BigDecimal amount;
            Direction direction;
            LocalDate txnDate;
            LocalDate dueDate = null;
            try {
                amount    = new BigDecimal(amtStr);
                direction = Direction.valueOf(dirStr);
                txnDate   = LocalDate.parse(dateStr);
                if (!dueStr.isEmpty()) dueDate = LocalDate.parse(dueStr);
            } catch (DateTimeParseException | IllegalArgumentException ex) {
                throw new InvalidInputException(
                        "Please fill in person, a positive amount, direction and a valid date.");
            }

            if (idStr.isEmpty()) {
                s.ledgerService().create(
                        u.getUserId(), person, amount, direction, txnDate, dueDate, note);
                WebSession.flash(req, "Ledger entry added.");
            } else {
                int id;
                try { id = Integer.parseInt(idStr); }
                catch (NumberFormatException ex) {
                    throw new InvalidInputException("Invalid entry id");
                }
                s.ledgerService().update(
                        u.getUserId(), id, person, amount, direction, txnDate, dueDate, note);
                WebSession.flash(req, "Ledger entry updated.");
            }
            ok[0] = true;
        });

        if (ok[0]) {
            resp.sendRedirect(req.getContextPath() + "/ledger");
        } else {
            // Re-render the form preserving what the user typed
            LedgerEntry stash = new LedgerEntry();
            stash.setPersonName(person);
            try { stash.setAmount(new BigDecimal(amtStr)); } catch (Exception ignored) {}
            try { stash.setDirection(Direction.valueOf(dirStr)); } catch (Exception ignored) {}
            try { stash.setTxnDate(LocalDate.parse(dateStr));    } catch (Exception ignored) {}
            try { if (!dueStr.isEmpty()) stash.setDueDate(LocalDate.parse(dueStr)); } catch (Exception ignored) {}
            stash.setNote(note);
            if (!idStr.isEmpty()) {
                try { stash.setLedgerId(Integer.parseInt(idStr)); } catch (Exception ignored) {}
            }
            showForm(req, resp, stash);
        }
    }

    // ============================================================== DELETE

    private void doDeleteEntry(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        User u = currentUser(req);
        Services s = services(req);
        String idStr = trim(req.getParameter("ledgerId"));

        safely(req, resp, () -> {
            int id;
            try { id = Integer.parseInt(idStr); }
            catch (NumberFormatException ex) {
                throw new InvalidInputException("Invalid entry id");
            }
            s.ledgerService().delete(u.getUserId(), id);
            WebSession.flash(req, "Ledger entry deleted.");
        });

        resp.sendRedirect(req.getContextPath() + "/ledger");
    }

    // ============================================================== SETTLE

    private void doSettle(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        User u = currentUser(req);
        Services s = services(req);
        String idStr  = trim(req.getParameter("ledgerId"));
        String action = trim(req.getParameter("action")).toLowerCase();

        safely(req, resp, () -> {
            int id;
            try { id = Integer.parseInt(idStr); }
            catch (NumberFormatException ex) {
                throw new InvalidInputException("Invalid entry id");
            }
            if ("reopen".equals(action)) {
                s.ledgerService().reopen(u.getUserId(), id);
                WebSession.flash(req, "Entry reopened.");
            } else {
                s.ledgerService().markSettled(u.getUserId(), id);
                WebSession.flash(req, "Entry marked as settled.");
            }
        });

        resp.sendRedirect(req.getContextPath() + "/ledger");
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }
}

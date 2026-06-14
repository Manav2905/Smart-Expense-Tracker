package com.expensetracker.web;

import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.Loan;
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
 * Loan / EMI management pages.
 *
 *   GET  /loans            -> list + summary
 *   GET  /loans/new        -> blank add form
 *   GET  /loans/edit?id=   -> edit form pre-filled
 *   POST /loans/save       -> create or update
 *   POST /loans/delete     -> delete by id
 *   POST /loans/pay        -> mark this month paid
 */
@WebServlet({"/loans", "/loans/new", "/loans/edit",
             "/loans/save", "/loans/delete", "/loans/pay"})
public class LoanServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String path = req.getRequestURI().substring(req.getContextPath().length());
        switch (path) {
            case "/loans/new"  -> showForm(req, resp, null);
            case "/loans/edit" -> showEditForm(req, resp);
            default            -> showList(req, resp);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String path = req.getRequestURI().substring(req.getContextPath().length());
        switch (path) {
            case "/loans/save"   -> doSave(req, resp);
            case "/loans/delete" -> doDeleteLoan(req, resp);
            case "/loans/pay"    -> doPay(req, resp);
            default -> resp.sendRedirect(req.getContextPath() + "/loans");
        }
    }

    // ---------------------------------------------------------------- list

    private void showList(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        User u = currentUser(req);
        Services s = services(req);
        safely(req, resp, () -> {
            List<Loan> loans = s.loanService().list(u.getUserId());
            req.setAttribute("loans",   loans);
            req.setAttribute("summary", s.loanService().summary(u.getUserId()));
        });
        req.setAttribute("flash", WebSession.consumeFlash(req));
        render(req, resp, "loans");
    }

    // ---------------------------------------------------------------- form

    private void showForm(HttpServletRequest req, HttpServletResponse resp, Loan prefill)
            throws ServletException, IOException {
        req.setAttribute("loan",      prefill);
        req.setAttribute("today",     LocalDate.now().toString());
        req.setAttribute("flash",     WebSession.consumeFlash(req));
        render(req, resp, "loan_form");
    }

    private void showEditForm(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        User u = currentUser(req);
        Services s = services(req);
        int id;
        try { id = Integer.parseInt(trim(req.getParameter("id"))); }
        catch (NumberFormatException ex) {
            resp.sendRedirect(req.getContextPath() + "/loans");
            return;
        }
        Optional<Loan> existing;
        try { existing = s.loanService().findById(u.getUserId(), id); }
        catch (Exception ex) {
            req.setAttribute("error", "Could not load loan: " + ex.getMessage());
            showForm(req, resp, null);
            return;
        }
        if (existing.isEmpty()) {
            WebSession.flash(req, "That loan was not found.");
            resp.sendRedirect(req.getContextPath() + "/loans");
            return;
        }
        showForm(req, resp, existing.get());
    }

    // ---------------------------------------------------------------- save

    private void doSave(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        User u = currentUser(req);
        Services s = services(req);

        String idStr      = trim(req.getParameter("loanId"));
        String loanType   = trim(req.getParameter("loanType"));
        String bankName   = trim(req.getParameter("bankName"));
        String principal  = trim(req.getParameter("principalAmount"));
        String rate       = trim(req.getParameter("interestRate"));
        String tenure     = trim(req.getParameter("tenureMonths"));
        String startDate  = trim(req.getParameter("startDate"));
        String note       = req.getParameter("note");

        final boolean[] ok = { false };
        safely(req, resp, () -> {
            BigDecimal p, r;
            int t;
            LocalDate d;
            try {
                p = new BigDecimal(principal);
                r = new BigDecimal(rate);
                t = Integer.parseInt(tenure);
                d = LocalDate.parse(startDate);
            } catch (DateTimeParseException | NumberFormatException ex) {
                throw new InvalidInputException(
                        "Please fill in valid numbers for principal, rate, tenure and start date.");
            }

            if (idStr.isEmpty()) {
                s.loanService().create(u.getUserId(), loanType, bankName, p, r, t, d, note);
                WebSession.flash(req, "Loan added.");
            } else {
                int id;
                try { id = Integer.parseInt(idStr); }
                catch (NumberFormatException ex) {
                    throw new InvalidInputException("Invalid loan id");
                }
                s.loanService().update(u.getUserId(), id, loanType, bankName, p, r, t, d, note);
                WebSession.flash(req, "Loan updated.");
            }
            ok[0] = true;
        });

        if (ok[0]) {
            resp.sendRedirect(req.getContextPath() + "/loans");
        } else {
            // Re-render the form preserving what the user typed
            Loan stash = new Loan();
            stash.setLoanType(loanType);
            stash.setBankName(bankName);
            try { stash.setPrincipalAmount(new BigDecimal(principal)); } catch (Exception ignored) {}
            try { stash.setInterestRate(new BigDecimal(rate));         } catch (Exception ignored) {}
            try { stash.setTenureMonths(Integer.parseInt(tenure));     } catch (Exception ignored) {}
            try { stash.setStartDate(LocalDate.parse(startDate));      } catch (Exception ignored) {}
            stash.setNote(note);
            if (!idStr.isEmpty()) {
                try { stash.setLoanId(Integer.parseInt(idStr)); } catch (Exception ignored) {}
            }
            showForm(req, resp, stash);
        }
    }

    private void doDeleteLoan(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        User u = currentUser(req);
        Services s = services(req);
        String idStr = trim(req.getParameter("loanId"));
        safely(req, resp, () -> {
            int id;
            try { id = Integer.parseInt(idStr); }
            catch (NumberFormatException ex) {
                throw new InvalidInputException("Invalid loan id");
            }
            s.loanService().delete(u.getUserId(), id);
            WebSession.flash(req, "Loan deleted.");
        });
        resp.sendRedirect(req.getContextPath() + "/loans");
    }

    private void doPay(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        User u = currentUser(req);
        Services s = services(req);
        String idStr = trim(req.getParameter("loanId"));
        safely(req, resp, () -> {
            int id;
            try { id = Integer.parseInt(idStr); }
            catch (NumberFormatException ex) {
                throw new InvalidInputException("Invalid loan id");
            }
            s.loanService().payCurrentMonth(u.getUserId(), id);
            WebSession.flash(req, "EMI for this month marked paid.");
        });
        resp.sendRedirect(req.getContextPath() + "/loans");
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }
}

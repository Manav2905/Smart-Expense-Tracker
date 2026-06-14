package com.expensetracker.web;

import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.Investment;
import com.expensetracker.model.User;
import com.expensetracker.service.InvestmentView;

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
 * Investments pages - list with live P/L, add / edit / delete.
 *
 *   GET  /investments            -> list + summary (live prices)
 *   GET  /investments/new        -> blank add form
 *   GET  /investments/edit?id=   -> edit form pre-filled
 *   POST /investments/save       -> create or update
 *   POST /investments/delete     -> delete by id
 */
@WebServlet({"/investments", "/investments/new", "/investments/edit",
             "/investments/save", "/investments/delete"})
public class InvestmentServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String path = req.getRequestURI().substring(req.getContextPath().length());
        switch (path) {
            case "/investments/new"  -> showForm(req, resp, null);
            case "/investments/edit" -> showEditForm(req, resp);
            default                  -> showList(req, resp);
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String path = req.getRequestURI().substring(req.getContextPath().length());
        switch (path) {
            case "/investments/save"   -> doSave(req, resp);
            case "/investments/delete" -> doDeleteInvestment(req, resp);
            default -> resp.sendRedirect(req.getContextPath() + "/investments");
        }
    }

    // ---------------------------------------------------------------- list

    private void showList(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        User u = currentUser(req);
        Services s = services(req);
        safely(req, resp, () -> {
            List<InvestmentView> views = s.investmentService().list(u.getUserId());
            req.setAttribute("views",   views);
            req.setAttribute("summary", s.investmentService().summary(views));
        });
        req.setAttribute("flash", WebSession.consumeFlash(req));
        render(req, resp, "investments");
    }

    // ---------------------------------------------------------------- form

    private void showForm(HttpServletRequest req, HttpServletResponse resp, Investment prefill)
            throws ServletException, IOException {
        req.setAttribute("inv",   prefill);
        req.setAttribute("today", LocalDate.now().toString());
        req.setAttribute("flash", WebSession.consumeFlash(req));
        render(req, resp, "investment_form");
    }

    private void showEditForm(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        User u = currentUser(req);
        Services s = services(req);
        int id;
        try { id = Integer.parseInt(trim(req.getParameter("id"))); }
        catch (NumberFormatException ex) {
            resp.sendRedirect(req.getContextPath() + "/investments");
            return;
        }
        Optional<Investment> existing;
        try { existing = s.investmentService().findById(u.getUserId(), id); }
        catch (Exception ex) {
            req.setAttribute("error", "Could not load investment: " + ex.getMessage());
            showForm(req, resp, null);
            return;
        }
        if (existing.isEmpty()) {
            WebSession.flash(req, "That investment was not found.");
            resp.sendRedirect(req.getContextPath() + "/investments");
            return;
        }
        showForm(req, resp, existing.get());
    }

    // ---------------------------------------------------------------- save

    private void doSave(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        User u = currentUser(req);
        Services s = services(req);

        String idStr      = trim(req.getParameter("investmentId"));
        String assetName  = trim(req.getParameter("assetName"));
        String ticker     = trim(req.getParameter("tickerSymbol"));
        String type       = trim(req.getParameter("investmentType"));
        String qtyStr     = trim(req.getParameter("quantity"));
        String priceStr   = trim(req.getParameter("purchasePrice"));
        String dateStr    = trim(req.getParameter("purchaseDate"));
        String manualStr  = trim(req.getParameter("manualPrice"));
        String note       = req.getParameter("note");

        final boolean[] ok = { false };
        safely(req, resp, () -> {
            BigDecimal qty, price;
            LocalDate purchaseDate;
            BigDecimal manualPrice = null;
            try {
                qty   = new BigDecimal(qtyStr);
                price = new BigDecimal(priceStr);
                purchaseDate = LocalDate.parse(dateStr);
                if (!manualStr.isEmpty()) manualPrice = new BigDecimal(manualStr);
            } catch (DateTimeParseException | NumberFormatException ex) {
                throw new InvalidInputException(
                        "Please fill in valid numbers for quantity, prices and a valid purchase date.");
            }

            if (idStr.isEmpty()) {
                s.investmentService().create(u.getUserId(), assetName, ticker, type,
                        qty, price, purchaseDate, manualPrice, note);
                WebSession.flash(req, "Investment added.");
            } else {
                int id;
                try { id = Integer.parseInt(idStr); }
                catch (NumberFormatException ex) {
                    throw new InvalidInputException("Invalid investment id");
                }
                s.investmentService().update(u.getUserId(), id, assetName, ticker, type,
                        qty, price, purchaseDate, manualPrice, note);
                WebSession.flash(req, "Investment updated.");
            }
            ok[0] = true;
        });

        if (ok[0]) {
            resp.sendRedirect(req.getContextPath() + "/investments");
        } else {
            Investment stash = new Investment();
            stash.setAssetName(assetName);
            stash.setTickerSymbol(ticker.isEmpty() ? null : ticker);
            stash.setInvestmentType(type);
            try { stash.setQuantity(new BigDecimal(qtyStr));         } catch (Exception ignored) {}
            try { stash.setPurchasePrice(new BigDecimal(priceStr));  } catch (Exception ignored) {}
            try { stash.setPurchaseDate(LocalDate.parse(dateStr));   } catch (Exception ignored) {}
            try { if (!manualStr.isEmpty()) stash.setManualPrice(new BigDecimal(manualStr)); }
            catch (Exception ignored) {}
            stash.setNote(note);
            if (!idStr.isEmpty()) {
                try { stash.setInvestmentId(Integer.parseInt(idStr)); } catch (Exception ignored) {}
            }
            showForm(req, resp, stash);
        }
    }

    private void doDeleteInvestment(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        User u = currentUser(req);
        Services s = services(req);
        String idStr = trim(req.getParameter("investmentId"));
        safely(req, resp, () -> {
            int id;
            try { id = Integer.parseInt(idStr); }
            catch (NumberFormatException ex) {
                throw new InvalidInputException("Invalid investment id");
            }
            s.investmentService().delete(u.getUserId(), id);
            WebSession.flash(req, "Investment deleted.");
        });
        resp.sendRedirect(req.getContextPath() + "/investments");
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }
}

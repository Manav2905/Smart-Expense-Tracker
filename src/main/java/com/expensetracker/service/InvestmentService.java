package com.expensetracker.service;

import com.expensetracker.dao.InvestmentDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.Investment;
import com.expensetracker.util.InputValidator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Investment business logic. Wraps the DAO + the live-price service into one
 * tidy facade that the servlet can call.
 */
public class InvestmentService {

    private final InvestmentDAO       dao;
    private final MarketPriceService  prices;

    public InvestmentService(InvestmentDAO dao, MarketPriceService prices) {
        this.dao    = dao;
        this.prices = prices;
    }

    public Investment create(int userId, String assetName, String tickerSymbol,
                             String investmentType, BigDecimal quantity,
                             BigDecimal purchasePrice, LocalDate purchaseDate,
                             BigDecimal manualPrice, String note)
            throws InvalidInputException, DatabaseException {

        validate(assetName, investmentType, quantity, purchasePrice, purchaseDate,
                 tickerSymbol, manualPrice, note);

        Investment i = new Investment();
        i.setUserId(userId);
        i.setAssetName(assetName.trim());
        i.setTickerSymbol(blankToNull(tickerSymbol));
        i.setInvestmentType(investmentType.trim());
        i.setQuantity(quantity);
        i.setPurchasePrice(purchasePrice);
        i.setPurchaseDate(purchaseDate);
        i.setManualPrice(i.hasTicker() ? null : manualPrice);
        i.setNote(blankToNull(note));
        dao.insert(i);
        return i;
    }

    public void update(int userId, int investmentId, String assetName, String tickerSymbol,
                       String investmentType, BigDecimal quantity, BigDecimal purchasePrice,
                       LocalDate purchaseDate, BigDecimal manualPrice, String note)
            throws InvalidInputException, DatabaseException {

        validate(assetName, investmentType, quantity, purchasePrice, purchaseDate,
                 tickerSymbol, manualPrice, note);

        Investment existing = dao.findById(investmentId, userId)
                .orElseThrow(() -> new InvalidInputException(
                        "No investment with id " + investmentId));

        existing.setAssetName(assetName.trim());
        existing.setTickerSymbol(blankToNull(tickerSymbol));
        existing.setInvestmentType(investmentType.trim());
        existing.setQuantity(quantity);
        existing.setPurchasePrice(purchasePrice);
        existing.setPurchaseDate(purchaseDate);
        existing.setManualPrice(existing.hasTicker() ? null : manualPrice);
        existing.setNote(blankToNull(note));

        if (!dao.update(existing)) {
            throw new DatabaseException("Update affected 0 rows for investment id=" + investmentId);
        }
    }

    public void delete(int userId, int investmentId)
            throws InvalidInputException, DatabaseException {
        if (!dao.delete(investmentId, userId)) {
            throw new InvalidInputException("No investment with id " + investmentId);
        }
    }

    public Optional<Investment> findById(int userId, int investmentId) throws DatabaseException {
        return dao.findById(investmentId, userId);
    }

    /** Live view: every row pulls its current price (if it has a ticker). */
    public List<InvestmentView> list(int userId) throws DatabaseException {
        List<Investment> rows = dao.findByUser(userId);
        List<InvestmentView> views = new ArrayList<>(rows.size());
        for (Investment i : rows) views.add(toView(i));
        return views;
    }

    public InvestmentSummary summary(List<InvestmentView> views) {
        BigDecimal invested = BigDecimal.ZERO;
        BigDecimal current  = BigDecimal.ZERO;
        for (InvestmentView v : views) {
            invested = invested.add(v.getInvestedAmount());
            current  = current.add(v.getCurrentValue());
        }
        return new InvestmentSummary(views.size(), invested, current);
    }

    private InvestmentView toView(Investment i) {
        if (i.hasTicker()) {
            Optional<MarketPriceService.Quote> q = prices.getQuote(i.getTickerSymbol());
            if (q.isPresent()) {
                return new InvestmentView(i, q.get().getPrice(), true, false);
            }
            // ticker set but API failed -> show purchase price as a flat fallback
            return new InvestmentView(i, i.getPurchasePrice(), false, true);
        }
        BigDecimal price = i.getManualPrice() != null ? i.getManualPrice() : i.getPurchasePrice();
        return new InvestmentView(i, price, false, false);
    }

    // ============================================================ helpers

    private static void validate(String assetName, String investmentType,
                                 BigDecimal quantity, BigDecimal purchasePrice,
                                 LocalDate purchaseDate, String tickerSymbol,
                                 BigDecimal manualPrice, String note)
            throws InvalidInputException {
        InputValidator.requireNonBlank(assetName, "Asset name");
        if (assetName.trim().length() > 120) {
            throw new InvalidInputException("Asset name must be at most 120 characters");
        }
        InputValidator.requireNonBlank(investmentType, "Investment type");
        if (quantity == null || quantity.signum() <= 0) {
            throw new InvalidInputException("Quantity must be greater than zero");
        }
        if (purchasePrice == null || purchasePrice.signum() <= 0) {
            throw new InvalidInputException("Purchase price must be greater than zero");
        }
        InputValidator.requireNotFuture(purchaseDate);
        if (tickerSymbol != null && tickerSymbol.length() > 40) {
            throw new InvalidInputException("Ticker symbol must be at most 40 characters");
        }
        if (manualPrice != null && manualPrice.signum() < 0) {
            throw new InvalidInputException("Manual price cannot be negative");
        }
        if (note != null && note.length() > 500) {
            throw new InvalidInputException("Note must be at most 500 characters");
        }
    }

    private static String blankToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}

package com.expensetracker.service;

import com.expensetracker.dao.BudgetDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.Budget;
import com.expensetracker.util.InputValidator;
import com.expensetracker.util.TransactionManager;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public class BudgetService {

    private final BudgetDAO budgetDAO;

    public BudgetService(BudgetDAO budgetDAO) {
        this.budgetDAO = budgetDAO;
    }

    /**
     * "Set" semantics: if a budget already exists for the same user / category /
     * month / year it is replaced. Done inside a single transaction so the
     * delete and the insert succeed or fail together - the user never loses
     * their old budget without getting a new one in its place.
     *
     * categoryId == null means an overall (cross-category) monthly budget.
     */
    public Budget setBudget(int userId, Integer categoryId, BigDecimal limit,
                            int month, int year)
            throws InvalidInputException, DatabaseException {

        InputValidator.requirePositiveAmount(limit);
        if (month < 1 || month > 12) {
            throw new InvalidInputException("Month must be between 1 and 12");
        }
        if (year < 2000 || year > 2100) {
            throw new InvalidInputException("Year is out of range");
        }

        Budget budget = new Budget(userId, categoryId, limit, month, year);

        TransactionManager.run(conn -> {
            budgetDAO.deleteIfExists(conn, userId, categoryId, month, year);
            budgetDAO.insert(conn, budget);
        });

        return budget;
    }

    public Optional<Budget> getOverall(int userId, int month, int year)
            throws DatabaseException {
        return budgetDAO.findOverall(userId, month, year);
    }

    public List<Budget> listForMonth(int userId, int month, int year)
            throws DatabaseException {
        return budgetDAO.findByMonth(userId, month, year);
    }
}

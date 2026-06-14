package com.expensetracker.dao;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Loan;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface LoanDAO {

    void insert(Loan l) throws DatabaseException;

    boolean update(Loan l) throws DatabaseException;

    boolean delete(int loanId, int userId) throws DatabaseException;

    Optional<Loan> findById(int loanId, int userId) throws DatabaseException;

    List<Loan> findByUser(int userId) throws DatabaseException;

    /**
     * Increments emis_paid and pins last_paid_month. Returns true on update,
     * false if the loan does not exist or already has that month logged.
     */
    boolean markPaidForMonth(int loanId, int userId, String yyyyMm) throws DatabaseException;

    /** Sum of outstanding (remaining EMIs * EMI) across active loans for a user. */
    BigDecimal totalOutstanding(int userId) throws DatabaseException;

    /** Sum of monthly EMI burden across active, not-fully-paid loans. */
    BigDecimal totalMonthlyEmi(int userId) throws DatabaseException;
}

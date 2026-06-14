package com.expensetracker.dao;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Investment;

import java.util.List;
import java.util.Optional;

public interface InvestmentDAO {

    void insert(Investment i) throws DatabaseException;

    boolean update(Investment i) throws DatabaseException;

    boolean delete(int investmentId, int userId) throws DatabaseException;

    Optional<Investment> findById(int investmentId, int userId) throws DatabaseException;

    List<Investment> findByUser(int userId) throws DatabaseException;
}

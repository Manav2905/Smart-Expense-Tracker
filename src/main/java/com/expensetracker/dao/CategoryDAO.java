package com.expensetracker.dao;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Category;

import java.util.List;
import java.util.Optional;

public interface CategoryDAO {

    List<Category> findAll() throws DatabaseException;

    Optional<Category> findById(int categoryId) throws DatabaseException;

    Optional<Category> findByName(String name) throws DatabaseException;
}

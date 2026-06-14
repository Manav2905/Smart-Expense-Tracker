package com.expensetracker.model;

/**
 * Lookup entity for expense categories (Food, Transport, etc.).
 * Maps to the dbo.Categories table.
 */
public class Category {

    private Integer categoryId;
    private String name;
    private String description;

    public Category() {
    }

    public Category(Integer categoryId, String name) {
        this.categoryId = categoryId;
        this.name = name;
    }

    public Integer getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Integer categoryId) {
        this.categoryId = categoryId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public String toString() {
        return name;   // used directly when listing categories on the console
    }
}

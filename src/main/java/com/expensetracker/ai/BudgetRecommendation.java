package com.expensetracker.ai;

import java.math.BigDecimal;

/**
 * A suggested monthly limit for one category, with the reasoning the
 * recommender used. categoryId is null for an "Overall" recommendation.
 */
public record BudgetRecommendation(
        Integer categoryId,
        String categoryName,
        BigDecimal suggestedLimit,
        String reason) {
}

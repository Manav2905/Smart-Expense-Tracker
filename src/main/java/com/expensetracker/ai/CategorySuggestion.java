package com.expensetracker.ai;

/**
 * A single category suggestion for an expense description.
 *
 * @param categoryId  the suggested category's id
 * @param categoryName  human-friendly name (used by the UI without an extra lookup)
 * @param confidence  0.0 = total guess, 1.0 = certain. Anything below ~0.4 the UI
 *                    should probably ignore or surface as "low confidence".
 * @param reason      short, human-readable explanation; helpful for debugging
 *                    and for showing the user *why* something was suggested.
 */
public record CategorySuggestion(
        int categoryId,
        String categoryName,
        double confidence,
        String reason) {
}

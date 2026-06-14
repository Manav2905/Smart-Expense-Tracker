package com.expensetracker.ai;

import com.expensetracker.exception.DatabaseException;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Strategy interface for "AI-ish" features in the expense tracker.
 *
 * Two implementations live behind this contract:
 *   - LocalAiClient: pure-Java keyword rules + statistics on the user's own
 *     data. No network, no API key, deterministic. The default.
 *   - HttpAiClient (Phase 4 step 6): calls an OpenAI-compatible HTTP endpoint.
 *     Opt-in via configuration once the user has an API key.
 *
 * Method-level design notes:
 *
 *   - suggestCategory(...) returns CompletableFuture so the UI can await
 *     with a timeout. The local impl returns instantly; a network impl
 *     would do real I/O on the analytics executor.
 *
 *   - Optional<CategorySuggestion> rather than a thrown exception, because
 *     "I don't know" is a legitimate answer for an AI. The UI then falls back
 *     to asking the user.
 *
 *   - generateInsights / recommendBudgets are synchronous because the
 *     caller is already on a menu-triggered code path that the user expects
 *     to block briefly. Easy to flip to async later if needed.
 */
public interface AiClient {

    /**
     * Try to guess the best category for an expense given its description.
     * Empty optional means "no good guess".
     */
    CompletableFuture<Optional<CategorySuggestion>> suggestCategory(String description);

    /**
     * Optional learning hook. Implementations may record (description, categoryId)
     * pairs so future suggestions improve. Local impl uses this for a tiny
     * naive-Bayes-ish model; HTTP impl can ignore it (no fine-tuning).
     */
    default void recordCategorization(String description, int categoryId) { /* no-op */ }

    /**
     * Produce a bulleted "what did I spend on" analysis for a given month.
     * The implementation decides which signals to surface (deltas vs prior
     * month, biggest spend, weekend vs weekday, etc.).
     */
    List<Insight> generateInsights(int userId, int month, int year)
            throws DatabaseException;

    /**
     * Propose a per-category budget for the upcoming month based on history.
     * Implementations should return a stable, sorted list so the UI is
     * predictable.
     */
    List<BudgetRecommendation> recommendBudgets(int userId)
            throws DatabaseException;

    /** Human-readable name (e.g. "local rules + history", "openai gpt-4"). */
    String describe();
}

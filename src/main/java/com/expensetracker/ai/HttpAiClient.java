package com.expensetracker.ai;

import com.expensetracker.dao.AnalyticsDAO;
import com.expensetracker.dao.ExpenseDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Category;
import com.expensetracker.service.CategoryService;
import com.expensetracker.exception.InvalidInputException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * AiClient implementation that calls an OpenAI-compatible chat-completions
 * endpoint for category suggestion. All the heavy DB-driven features
 * (insights, budget recommendations) are delegated to LocalAiClient \u2014 those
 * tasks are pure statistics over the user's own data and gain nothing from
 * an LLM.
 *
 * Activated when db.properties contains:
 *     ai.endpoint=https://api.openai.com/v1/chat/completions
 *     ai.apiKey=sk-...
 *     ai.model=gpt-4o-mini       (optional, defaults below)
 *
 * Zero new dependencies \u2014 uses JDK 11's java.net.http.HttpClient and a tiny
 * hand-rolled JSON helper. Good enough for the one specific request/response
 * shape we care about.
 */
public class HttpAiClient implements AiClient {

    private static final String DEFAULT_MODEL = "gpt-4o-mini";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

    private final String endpoint;
    private final String apiKey;
    private final String model;

    private final HttpClient http;
    private final ExecutorService executor;
    private final LocalAiClient fallback;        // for non-suggest features
    private final CategoryService categoryService;

    public HttpAiClient(String endpoint, String apiKey, String model,
                        ExecutorService executor,
                        ExpenseDAO expenseDAO,
                        AnalyticsDAO analyticsDAO,
                        CategoryService categoryService) {
        this.endpoint = endpoint;
        this.apiKey   = apiKey;
        this.model    = (model == null || model.isBlank()) ? DEFAULT_MODEL : model;
        this.executor = executor;
        this.categoryService = categoryService;
        this.fallback = new LocalAiClient(expenseDAO, analyticsDAO, categoryService);

        // Build one client; HttpClient is thread-safe and reuses connections.
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    @Override
    public String describe() {
        return "openai-compatible (" + model + ")";
    }

    // ------------------------------------------------------------------ suggest

    @Override
    public CompletableFuture<Optional<CategorySuggestion>> suggestCategory(String description) {
        if (description == null || description.isBlank()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        return CompletableFuture
                .supplyAsync(() -> callLlm(description), executor)
                .exceptionally(ex -> {
                    System.out.println("[ai] http call failed: " + rootCause(ex).getMessage());
                    // Fall back to local rules so the user is never blocked by network issues.
                    return fallback.suggestCategory(description).getNow(Optional.empty());
                });
    }

    private Optional<CategorySuggestion> callLlm(String description) {
        // Build the cheapest sensible prompt: list valid category names, ask
        // for one of them. Lower temperature so the answer is stable.
        String allowedCategories;
        try {
            allowedCategories = String.join(", ",
                    categoryService.listAll().stream().map(Category::getName).toList());
        } catch (DatabaseException e) {
            return Optional.empty();
        }

        String userMsg = "Pick the best category for this expense description. "
                + "Reply with ONLY the category name, nothing else.\n"
                + "Allowed categories: " + allowedCategories + "\n"
                + "Description: " + description;

        String body = "{"
                + "\"model\":\"" + escape(model) + "\","
                + "\"temperature\":0.2,"
                + "\"messages\":[{"
                + "\"role\":\"user\",\"content\":\"" + escape(userMsg) + "\""
                + "}]}";

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        try {
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() / 100 != 2) {
                System.out.println("[ai] http " + resp.statusCode() + ": " + resp.body());
                return Optional.empty();
            }
            String raw = extractContent(resp.body());
            if (raw == null || raw.isBlank()) return Optional.empty();

            String guess = raw.trim();
            // LLMs sometimes wrap in quotes or trailing punctuation; strip them.
            if (guess.startsWith("\"") && guess.endsWith("\"") && guess.length() > 1) {
                guess = guess.substring(1, guess.length() - 1);
            }
            guess = guess.replaceAll("[.\\s]+$", "");

            Category match = lookupByName(guess);
            if (match == null) return Optional.empty();

            return Optional.of(new CategorySuggestion(
                    match.getCategoryId(), match.getName(), 0.80,
                    "LLM (" + model + ")"));
        } catch (Exception e) {
            // Bubble up as a CompletionException so exceptionally() can handle it.
            throw new RuntimeException(e);
        }
    }

    // -------------------------------------------- non-suggest features: delegate

    @Override
    public List<Insight> generateInsights(int userId, int month, int year)
            throws DatabaseException {
        return fallback.generateInsights(userId, month, year);
    }

    @Override
    public List<BudgetRecommendation> recommendBudgets(int userId)
            throws DatabaseException {
        return fallback.recommendBudgets(userId);
    }

    @Override
    public void recordCategorization(String description, int categoryId) {
        // LLM has no fine-tuning hook; keep the local impl's stats in sync
        // in case we ever fall back mid-session.
        fallback.recordCategorization(description, categoryId);
    }

    // ----------------------------------------------------------------- helpers

    private Category lookupByName(String name) {
        try {
            return categoryService.requireByName(name);
        } catch (InvalidInputException | DatabaseException e) {
            // Case-insensitive retry: LLM may have title-cased differently.
            try {
                String lower = name.toLowerCase(Locale.ROOT);
                for (Category c : categoryService.listAll()) {
                    if (c.getName().toLowerCase(Locale.ROOT).equals(lower)) return c;
                }
            } catch (DatabaseException ignored) { }
            return null;
        }
    }

    private static Throwable rootCause(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) cur = cur.getCause();
        return cur;
    }

    /** Escape a string for embedding inside a JSON double-quoted value. */
    static String escape(String s) {
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"'  -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else          out.append(c);
                }
            }
        }
        return out.toString();
    }

    /**
     * Pull out the assistant's text from an OpenAI-style response.
     * Tolerant, regex-light parser: scans for the first
     * "content":"..." after the first "message" key. Good enough for the
     * fixed response shape we ask for; if the schema changes we return null
     * and the caller treats it as "no suggestion".
     */
    static String extractContent(String json) {
        int msg = json.indexOf("\"message\"");
        if (msg < 0) return null;
        int contentKey = json.indexOf("\"content\"", msg);
        if (contentKey < 0) return null;
        int colon = json.indexOf(':', contentKey);
        if (colon < 0) return null;
        int firstQuote = json.indexOf('"', colon);
        if (firstQuote < 0) return null;

        StringBuilder out = new StringBuilder();
        for (int i = firstQuote + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                char n = json.charAt(++i);
                switch (n) {
                    case '"'  -> out.append('"');
                    case '\\' -> out.append('\\');
                    case '/'  -> out.append('/');
                    case 'n'  -> out.append('\n');
                    case 'r'  -> out.append('\r');
                    case 't'  -> out.append('\t');
                    case 'u'  -> {
                        if (i + 4 >= json.length()) return out.toString();
                        out.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                        i += 4;
                    }
                    default -> out.append(n);
                }
            } else if (c == '"') {
                return out.toString();
            } else {
                out.append(c);
            }
        }
        return null;        // unterminated string
    }
}

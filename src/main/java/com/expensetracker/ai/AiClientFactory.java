package com.expensetracker.ai;

import com.expensetracker.dao.AnalyticsDAO;
import com.expensetracker.dao.ExpenseDAO;
import com.expensetracker.service.CategoryService;
import com.expensetracker.util.AppConfig;

import java.util.concurrent.ExecutorService;

/**
 * Picks the right AiClient implementation at startup time.
 *
 * Rules:
 *   - If db.properties has BOTH ai.endpoint and ai.apiKey set, build HttpAiClient.
 *   - Otherwise return LocalAiClient (the default \u2014 zero config, no network).
 *
 * Centralising this here means ExpenseTrackerApp doesn't need to know
 * about either implementation \u2014 it just gets back an AiClient and uses it.
 */
public final class AiClientFactory {

    private AiClientFactory() { }

    public static AiClient build(ExpenseDAO expenseDAO,
                                 AnalyticsDAO analyticsDAO,
                                 CategoryService categoryService,
                                 ExecutorService executor) {

        String endpoint = AppConfig.get("ai.endpoint");
        String apiKey   = AppConfig.get("ai.apiKey");
        String model    = AppConfig.get("ai.model");

        boolean haveHttp = endpoint != null && !endpoint.isBlank()
                && apiKey != null && !apiKey.isBlank();

        if (haveHttp) {
            return new HttpAiClient(endpoint.trim(), apiKey.trim(), model,
                    executor, expenseDAO, analyticsDAO, categoryService);
        }
        return new LocalAiClient(expenseDAO, analyticsDAO, categoryService);
    }
}

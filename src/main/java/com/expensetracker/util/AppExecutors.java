package com.expensetracker.util;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Single home for the application's background thread pools.
 *
 * Why a class instead of "just call Executors.newFixedThreadPool() somewhere"?
 *   - Centralises naming so threads show up as "analytics-3" in stack traces.
 *   - Centralises shutdown so we don't leak non-daemon threads on JVM exit.
 *   - Lets services receive the executor via their constructor (testable).
 *
 * Sizing: analytics work is I/O-bound (waiting on JDBC), so the pool can be
 * larger than the number of CPU cores. We keep it modest and well below the
 * Hikari pool size (10) so we never starve the connection pool.
 */
public final class AppExecutors {

    private final ExecutorService analytics;

    public AppExecutors() {
        this.analytics = Executors.newFixedThreadPool(4, namedFactory("analytics"));

        // Make sure the pool is drained when the JVM is shutting down,
        // so a Ctrl-C doesn't leave Hikari/JDBC threads dangling.
        Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown, "executors-shutdown"));
    }

    public ExecutorService analytics() {
        return analytics;
    }

    public void shutdown() {
        analytics.shutdown();
        try {
            if (!analytics.awaitTermination(5, TimeUnit.SECONDS)) {
                analytics.shutdownNow();
            }
        } catch (InterruptedException ie) {
            analytics.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /** Daemon threads with a stable, debuggable name like "analytics-3". */
    private static ThreadFactory namedFactory(String prefix) {
        AtomicInteger n = new AtomicInteger(1);
        return r -> {
            Thread t = new Thread(r, prefix + "-" + n.getAndIncrement());
            t.setDaemon(true);          // don't keep the JVM alive on its own
            return t;
        };
    }
}

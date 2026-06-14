package com.expensetracker.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Periodically asks {@link RecurringExpenseService} to materialise any rules
 * whose {@code next_due} has arrived.
 *
 * Why a separate class instead of a Thread?
 *   - {@link ScheduledExecutorService} gives us "run at startup, then every N
 *     minutes" out of the box, with graceful shutdown semantics.
 *   - A single-thread scheduler guarantees the tick never overlaps with
 *     itself, so two threads can't try to materialise the same rule twice.
 *
 * Why also wrap the call in try/catch?
 *   - A ScheduledExecutorService stops scheduling further runs the moment
 *     a task throws an uncaught exception. Swallowing exceptions inside the
 *     task keeps the ticker alive across transient DB errors.
 */
public class RecurringScheduler {

    private static final Logger log = LoggerFactory.getLogger(RecurringScheduler.class);

    /** How often to wake up and look for due rules. */
    private static final long PERIOD_MINUTES = 60;
    /** Wait this long before the first run so the web server is fully up. */
    private static final long INITIAL_DELAY_SECONDS = 10;

    private final RecurringExpenseService service;
    private final ScheduledExecutorService scheduler;

    public RecurringScheduler(RecurringExpenseService service) {
        this.service = service;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "recurring-scheduler");
            t.setDaemon(true);          // never block JVM exit
            return t;
        });
    }

    public void start() {
        log.info("[recurring] scheduler starting (period={} min)", PERIOD_MINUTES);
        scheduler.scheduleAtFixedRate(
                this::tickQuietly,
                INITIAL_DELAY_SECONDS,
                PERIOD_MINUTES * 60,
                TimeUnit.SECONDS);
    }

    /** Exposed so an admin endpoint or test could force a run. */
    public int tickNow() {
        try {
            int n = service.runDue(LocalDate.now());
            log.info("[recurring] tickNow processed {} rule(s)", n);
            return n;
        } catch (Exception ex) {
            log.warn("[recurring] tickNow failed", ex);
            return 0;
        }
    }

    private void tickQuietly() {
        try {
            int n = service.runDue(LocalDate.now());
            if (n > 0) log.info("[recurring] tick processed {} rule(s)", n);
        } catch (Throwable t) {
            // Swallow everything so the scheduler keeps ticking.
            log.warn("[recurring] tick failed (will retry next period)", t);
        }
    }

    public void shutdown() {
        log.info("[recurring] scheduler shutting down");
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(3, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException ie) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}

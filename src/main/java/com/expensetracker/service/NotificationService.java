package com.expensetracker.service;

import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.BudgetStatus;
import com.expensetracker.model.MonthlyReport;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Asynchronous budget-alert service.
 *
 * Producer/consumer with a single bounded BlockingQueue:
 *   - Producers (the expense service) call submit(...) and return immediately.
 *   - One dedicated worker thread runs in a loop calling queue.take(), which
 *     blocks until something arrives, and prints any "budget exceeded" lines
 *     to the console.
 *
 * Single-consumer is deliberate. It means we never have to lock the alert
 * code itself, and we get strictly serial output (no two warnings interleaving).
 *
 * Why a separate dedicated thread instead of the shared analytics executor?
 *   - The analytics pool is for short fan-out work; we don't want a long-lived
 *     blocking task ("forever loop on queue.take()") sitting inside it.
 *   - It makes shutdown semantics obvious.
 */
public class NotificationService {

    /** Lightweight event payload \u2014 just enough to redo the budget check. */
    public record BudgetCheckEvent(int userId, int month, int year) {}

    /** Pause-pill used to unblock take() during shutdown. */
    private static final BudgetCheckEvent SHUTDOWN_SIGNAL =
            new BudgetCheckEvent(Integer.MIN_VALUE, 0, 0);

    private final BlockingQueue<BudgetCheckEvent> queue = new LinkedBlockingQueue<>(256);
    private final AnalyticsService analyticsService;
    private final Thread worker;
    private volatile boolean running = true;

    public NotificationService(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
        this.worker = new Thread(this::consumeLoop, "notifications-1");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    /**
     * Producer side. Drops an event onto the queue and returns immediately.
     * Uses offer() with a short timeout instead of put() so a hopelessly
     * backed-up consumer can't freeze the UI \u2014 we drop the event and warn.
     */
    public void submit(BudgetCheckEvent event) {
        try {
            boolean queued = queue.offer(event, 50, TimeUnit.MILLISECONDS);
            if (!queued) {
                System.err.println("[notifications] queue full, dropping event " + event);
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Graceful shutdown: stops accepting new work, lets the worker drain
     * everything already in the queue, then interrupts if it hangs.
     */
    public void shutdown() {
        // Wait up to ~3 seconds for the worker to finish whatever is in flight
        // plus anything already queued. We poll instead of blocking forever
        // because a stuck DB call shouldn't keep the JVM up.
        long deadlineMs = System.currentTimeMillis() + 3_000;
        while (!queue.isEmpty() && System.currentTimeMillis() < deadlineMs) {
            try { Thread.sleep(20); } catch (InterruptedException ie) {
                Thread.currentThread().interrupt(); break;
            }
        }

        running = false;
        queue.offer(SHUTDOWN_SIGNAL);   // wake the worker if it's parked in take()
        try {
            worker.join(1_000);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
        if (worker.isAlive()) worker.interrupt();
    }

    // --- consumer loop -------------------------------------------------------

    private void consumeLoop() {
        while (running) {
            BudgetCheckEvent event;
            try {
                event = queue.take();    // blocks until something arrives
            } catch (InterruptedException ie) {
                // Either shutdown() interrupted us or the JVM is going down.
                Thread.currentThread().interrupt();
                break;
            }
            if (event == SHUTDOWN_SIGNAL) break;

            try {
                handle(event);
            } catch (Exception ex) {
                // Never let an exception kill the worker thread.
                System.err.println("[notifications] error handling " + event + ": " + ex.getMessage());
            }
        }
    }

    private void handle(BudgetCheckEvent event) throws DatabaseException {
        MonthlyReport report = analyticsService.monthlyReport(
                event.userId(), event.month(), event.year());

        List<String> warnings = new ArrayList<>();
        for (BudgetStatus bs : report.getBudgetStatus()) {
            if (bs.isOverBudget()) {
                warnings.add(String.format("  ! %s over budget (limit %s, spent %s)",
                        bs.getCategoryName(), bs.getLimit(), bs.getSpent()));
            }
        }

        if (!warnings.isEmpty()) {
            // Sleep briefly so the alert doesn't smash into the user's prompt mid-keystroke.
            try { Thread.sleep(50); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
            System.out.println();
            System.out.println("[budget alert]");
            warnings.forEach(System.out::println);
        }
    }
}

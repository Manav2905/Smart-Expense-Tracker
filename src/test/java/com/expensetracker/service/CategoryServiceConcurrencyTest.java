package com.expensetracker.service;

import com.expensetracker.dao.CategoryDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.Category;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Concurrency check for the thread-safe CategoryService cache.
 *
 * The test launches many threads that all race to call requireByName(...)
 * before the cache is populated, then asserts:
 *   - the underlying DAO.findAll() ran EXACTLY ONCE (no duplicate loads),
 *   - no thread saw a partially-built cache (no NPE / wrong category),
 *   - every thread got the same category back.
 *
 * A CountDownLatch starts all workers at the same instant to maximise
 * the chance that the race would actually fire if the code were broken.
 */
class CategoryServiceConcurrencyTest {

    @Test
    void cacheLoadsOnceUnderConcurrentAccess() throws Exception {
        CountingCategoryDAO fakeDao = new CountingCategoryDAO();
        CategoryService svc = new CategoryService(fakeDao);

        final int threadCount = 50;
        CountDownLatch start = new CountDownLatch(1);          // green-light
        CountDownLatch done  = new CountDownLatch(threadCount); // finish line
        AtomicInteger errors = new AtomicInteger();

        for (int i = 0; i < threadCount; i++) {
            Thread t = new Thread(() -> {
                try {
                    start.await();                              // park until released
                    Category c = svc.requireByName("Food");
                    assertEquals(3, c.getCategoryId());
                } catch (Throwable th) {
                    errors.incrementAndGet();
                } finally {
                    done.countDown();
                }
            }, "cat-test-" + i);
            t.setDaemon(true);
            t.start();
        }

        // Release every worker at once and wait for them to finish.
        start.countDown();
        assertTrue(done.await(5, TimeUnit.SECONDS), "workers did not finish in time");

        assertEquals(0, errors.get(), "some threads saw an inconsistent cache");
        assertEquals(1, fakeDao.callCount.get(),
                "DAO.findAll() should be called exactly once, was " + fakeDao.callCount);

        // Sanity: still returns correct data after the storm.
        assertEquals(3, svc.requireByName("food").getCategoryId());
    }

    @Test
    void invalidateForcesAReloadOnNextRead() throws Exception {
        CountingCategoryDAO fakeDao = new CountingCategoryDAO();
        CategoryService svc = new CategoryService(fakeDao);

        svc.requireByName("Food");
        svc.requireByName("Transport");
        assertEquals(1, fakeDao.callCount.get());

        svc.invalidate();
        svc.requireByName("Food");
        assertEquals(2, fakeDao.callCount.get(), "expected one reload after invalidate()");
    }

    // ------------------------------------------------------------------ fake

    /** Tiny in-memory CategoryDAO that counts how often findAll() is called. */
    private static final class CountingCategoryDAO implements CategoryDAO {

        final AtomicInteger callCount = new AtomicInteger();

        private final List<Category> data = List.of(
                new Category(1, "Education"),
                new Category(2, "Entertainment"),
                new Category(3, "Food"),
                new Category(4, "Healthcare"),
                new Category(5, "Other"),
                new Category(6, "Shopping"),
                new Category(7, "Transport"),
                new Category(8, "Utilities"));

        @Override
        public List<Category> findAll() throws DatabaseException {
            callCount.incrementAndGet();
            // Tiny pause makes the race window wider so a broken
            // implementation would actually crash here.
            try { Thread.sleep(20); } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            return new ArrayList<>(data);
        }

        @Override
        public Optional<Category> findById(int id) {
            return data.stream().filter(c -> c.getCategoryId() == id).findFirst();
        }

        @Override
        public Optional<Category> findByName(String name) {
            return data.stream()
                    .filter(c -> c.getName().equalsIgnoreCase(name))
                    .findFirst();
        }
    }
}

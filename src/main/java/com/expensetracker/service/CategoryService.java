package com.expensetracker.service;

import com.expensetracker.dao.CategoryDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.Category;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Categories almost never change, so we cache them in-memory after the first DB hit.
 *
 * Thread-safety notes (Phase 3):
 *   - All three views (list, by-id, by-name) live inside a single immutable Snapshot
 *     so a reader can never see a partially-built cache.
 *   - The reference is volatile, which gives us the happens-before edge between the
 *     thread that builds the snapshot and any thread that later reads it.
 *   - The fast path is lock-free; only the initial load enters the synchronized block.
 *     This is the classic double-checked-locking idiom.
 */
public class CategoryService {

    private final CategoryDAO categoryDAO;

    // The whole cache, swapped atomically via a single reference assignment.
    private volatile Snapshot snapshot;

    public CategoryService(CategoryDAO categoryDAO) {
        this.categoryDAO = categoryDAO;
    }

    public List<Category> listAll() throws DatabaseException {
        return load().list;
    }

    public Optional<Category> findById(int id) throws DatabaseException {
        return Optional.ofNullable(load().byId.get(id));
    }

    /**
     * Case-insensitive lookup. Throws InvalidInputException if not found because
     * in our app the caller typed it and expects feedback.
     */
    public Category requireByName(String name)
            throws DatabaseException, InvalidInputException {
        Category c = load().byNameLower.get(name.toLowerCase());
        if (c == null) {
            throw new InvalidInputException("Unknown category: " + name);
        }
        return c;
    }

    /** Forces a refresh on the next read (handy for tests / admin actions). */
    public synchronized void invalidate() {
        snapshot = null;
    }

    // --- internals -------------------------------------------------------

    private Snapshot load() throws DatabaseException {
        Snapshot local = snapshot;             // single volatile read
        if (local != null) return local;
        return loadSlow();
    }

    private synchronized Snapshot loadSlow() throws DatabaseException {
        // Re-check inside the lock — another thread may have populated it
        // while we were waiting to acquire the monitor.
        if (snapshot != null) return snapshot;

        List<Category> fresh = categoryDAO.findAll();
        Map<Integer, Category> byId = new HashMap<>(fresh.size() * 2);
        Map<String, Category> byNameLower = new HashMap<>(fresh.size() * 2);
        for (Category c : fresh) {
            byId.put(c.getCategoryId(), c);
            byNameLower.put(c.getName().toLowerCase(), c);
        }

        Snapshot built = new Snapshot(
                Collections.unmodifiableList(fresh),
                Collections.unmodifiableMap(byId),
                Collections.unmodifiableMap(byNameLower));
        snapshot = built;                      // publish once, atomically
        return built;
    }

    /**
     * Final fields reached through a volatile reference are guaranteed
     * to be fully constructed when another thread reads them.
     */
    private static final class Snapshot {
        final List<Category> list;
        final Map<Integer, Category> byId;
        final Map<String, Category> byNameLower;

        Snapshot(List<Category> list,
                 Map<Integer, Category> byId,
                 Map<String, Category> byNameLower) {
            this.list = list;
            this.byId = byId;
            this.byNameLower = byNameLower;
        }
    }
}

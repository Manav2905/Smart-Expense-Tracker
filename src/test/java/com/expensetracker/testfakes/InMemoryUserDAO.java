package com.expensetracker.testfakes;

import com.expensetracker.dao.UserDAO;
import com.expensetracker.exception.DatabaseException;
import com.expensetracker.model.User;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hand-rolled in-memory UserDAO for the test suite.
 *
 * Why no Mockito? The project already builds clean fakes for CategoryDAO
 * (see CategoryServiceConcurrencyTest) and we want the test classpath to
 * stay tiny - dragging in Mockito + Byte Buddy doubles the test JVM
 * startup time for very little gain on the handful of DAO methods we use.
 *
 * Behaviour notes:
 *   - insert() assigns a synthetic auto-increment id, just like SQL Server.
 *   - existsByUsernameOrEmail mimics the OR-match in UserDAOImpl's SQL.
 *   - listAll() returns a defensive copy so a test can't mutate the store.
 */
public final class InMemoryUserDAO implements UserDAO {

    private final List<User> store = new ArrayList<>();
    private final AtomicInteger nextId = new AtomicInteger(1);

    @Override
    public synchronized void insert(User user) throws DatabaseException {
        user.setUserId(nextId.getAndIncrement());
        user.setCreatedAt(LocalDateTime.now());
        store.add(copy(user));
    }

    @Override
    public synchronized Optional<User> findByUsername(String username) {
        return store.stream()
                .filter(u -> u.getUsername().equals(username))
                .findFirst()
                .map(this::copy);
    }

    @Override
    public synchronized Optional<User> findById(int userId) {
        return store.stream()
                .filter(u -> u.getUserId() != null && u.getUserId() == userId)
                .findFirst()
                .map(this::copy);
    }

    @Override
    public synchronized Optional<User> findByEmail(String email) {
        return store.stream()
                .filter(u -> u.getEmail().equalsIgnoreCase(email))
                .findFirst()
                .map(this::copy);
    }

    @Override
    public synchronized boolean existsByUsernameOrEmail(String username, String email) {
        return store.stream().anyMatch(u ->
                u.getUsername().equals(username) || u.getEmail().equalsIgnoreCase(email));
    }

    @Override
    public synchronized List<User> listAll() {
        List<User> out = new ArrayList<>(store.size());
        for (User u : store) out.add(copy(u));
        return out;
    }

    @Override
    public synchronized void updatePassword(int userId, String passwordHash) {
        for (User u : store) {
            if (u.getUserId() != null && u.getUserId() == userId) {
                u.setPasswordHash(passwordHash);
                return;
            }
        }
    }

    @Override
    public synchronized void setAdmin(int userId, boolean admin) {
        for (User u : store) {
            if (u.getUserId() != null && u.getUserId() == userId) {
                u.setAdmin(admin);
                return;
            }
        }
    }

    /** Defensive copy so tests can't mutate the store via a returned User. */
    private User copy(User src) {
        User u = new User();
        u.setUserId(src.getUserId());
        u.setUsername(src.getUsername());
        u.setEmail(src.getEmail());
        u.setPasswordHash(src.getPasswordHash());
        u.setCreatedAt(src.getCreatedAt());
        u.setAdmin(src.isAdmin());
        return u;
    }
}

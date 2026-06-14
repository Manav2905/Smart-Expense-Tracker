package com.expensetracker.main;

import com.expensetracker.model.User;

/**
 * Tiny container for the user that is currently logged in on the console.
 * Acts as our "logged-in state" for the duration of the process.
 *
 * In Phase 5 (servlets) this concept is replaced by HttpSession.
 */
class Session {

    private User currentUser;

    boolean isLoggedIn() {
        return currentUser != null;
    }

    User getCurrentUser() {
        return currentUser;
    }

    void login(User user) {
        this.currentUser = user;
    }

    void logout() {
        this.currentUser = null;
    }
}

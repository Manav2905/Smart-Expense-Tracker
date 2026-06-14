package com.expensetracker.web;

import com.expensetracker.model.User;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * Tiny helpers for the HttpSession data we care about.
 *
 * Centralises the attribute keys so a typo can't accidentally create two
 * different "user" attributes in different servlets.
 */
public final class WebSession {

    public static final String KEY_USER  = "session.user";
    public static final String KEY_FLASH = "session.flash";

    private WebSession() { }

    public static User currentUser(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        return s == null ? null : (User) s.getAttribute(KEY_USER);
    }

    public static void login(HttpServletRequest req, User u) {
        // Renew the session id on login to mitigate session fixation.
        HttpSession old = req.getSession(false);
        if (old != null) old.invalidate();
        HttpSession s = req.getSession(true);
        s.setAttribute(KEY_USER, u);
    }

    public static void logout(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        if (s != null) s.invalidate();
    }

    /** Sets a one-shot message that the next page can render and clear. */
    public static void flash(HttpServletRequest req, String message) {
        req.getSession(true).setAttribute(KEY_FLASH, message);
    }

    public static String consumeFlash(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        if (s == null) return null;
        String msg = (String) s.getAttribute(KEY_FLASH);
        if (msg != null) s.removeAttribute(KEY_FLASH);
        return msg;
    }
}

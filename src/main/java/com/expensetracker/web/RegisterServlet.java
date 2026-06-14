package com.expensetracker.web;

import com.expensetracker.util.AppConfig;
import com.expensetracker.util.InputValidator;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

/**
 * GET  /register : render the username + password form
 * POST /register : stash the typed values in session and bounce to Google.
 *                  The OAuth callback verifies the email and creates the
 *                  account with the chosen username + password.
 */
@WebServlet("/register")
public class RegisterServlet extends BaseServlet {

    private static final String CFG_ALLOW_SELF_REGISTRATION = "auth.allowSelfRegistration";
    public static final String SESSION_PENDING_REG          = "auth.pendingRegistration";

    private static boolean allowSelfRegistration() {
        return Boolean.parseBoolean(AppConfig.get(CFG_ALLOW_SELF_REGISTRATION, "true"));
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        if (currentUser(req) != null) {
            resp.sendRedirect(req.getContextPath() + "/home");
            return;
        }
        if (!allowSelfRegistration()) {
            WebSession.flash(req, "Self-registration is disabled. Please contact an admin.");
            resp.sendRedirect(req.getContextPath() + "/login");
            return;
        }
        req.setAttribute("flash", WebSession.consumeFlash(req));
        render(req, resp, "register");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        if (!allowSelfRegistration()) {
            WebSession.flash(req, "Self-registration is disabled. Please contact an admin.");
            resp.sendRedirect(req.getContextPath() + "/login");
            return;
        }

        String username = trim(req.getParameter("username"));
        String password = trim(req.getParameter("password"));

        try {
            InputValidator.requireUsername(username);
            InputValidator.requirePassword(password);

            // Email is supplied by Google after verification. Stash the typed
            // username/password in session and bounce to Google; the callback
            // creates the local account using the verified email.
            PendingRegistration pending = new PendingRegistration(username, password);
            HttpSession session = req.getSession(true);
            session.setAttribute(SESSION_PENDING_REG, pending);
            resp.sendRedirect(req.getContextPath() + "/oauth/google/start?mode=register");

        } catch (Exception ex) {
            req.setAttribute("error", ex.getMessage());
            req.setAttribute("username", username);
            render(req, resp, "register");
        }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    /** Snapshot of register-form values held in session while Google verifies the email. */
    public record PendingRegistration(String username, String password)
            implements java.io.Serializable { }
}

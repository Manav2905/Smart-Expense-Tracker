package com.expensetracker.web;

import com.expensetracker.exception.InvalidInputException;
import com.expensetracker.model.User;
import com.expensetracker.service.GoogleOAuthService;
import com.expensetracker.util.InputValidator;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

/**
 * Google OAuth login/signup endpoint.
 */
@WebServlet({"/oauth/google/start", "/oauth/google/callback"})
public class GoogleOAuthServlet extends BaseServlet {

    private static final String SESSION_STATE_KEY = "oauth.google.state";
    private static final String SESSION_MODE_KEY  = "oauth.google.mode";

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String path = req.getServletPath();
        if ("/oauth/google/start".equals(path)) {
            handleStart(req, resp);
            return;
        }
        handleCallback(req, resp);
    }

    private void handleStart(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        GoogleOAuthService oauth = services(req).googleOAuthService();
        if (oauth == null || !oauth.isEnabled()) {
            WebSession.flash(req, "Google sign-in is not configured.");
            resp.sendRedirect(req.getContextPath() + "/login");
            return;
        }

        String state = oauth.newState();
        HttpSession session = req.getSession(true);
        session.setAttribute(SESSION_STATE_KEY, state);

        String mode = trim(req.getParameter("mode"));
        if ("register".equals(mode)) {
            session.setAttribute(SESSION_MODE_KEY, "register");
        } else {
            session.removeAttribute(SESSION_MODE_KEY);
        }

        String redirectUri = buildRedirectUri(req);
        String authUrl = oauth.buildAuthorizationUrl(redirectUri, state);
        resp.sendRedirect(authUrl);
    }

    private void handleCallback(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        GoogleOAuthService oauth = services(req).googleOAuthService();
        if (oauth == null || !oauth.isEnabled()) {
            WebSession.flash(req, "Google sign-in is not configured.");
            resp.sendRedirect(req.getContextPath() + "/login");
            return;
        }

        String error = trim(req.getParameter("error"));
        if (!error.isEmpty()) {
            WebSession.flash(req, "Google sign-in was cancelled or denied.");
            resp.sendRedirect(req.getContextPath() + "/login");
            return;
        }

        String state = trim(req.getParameter("state"));
        HttpSession session = req.getSession(false);
        String expectedState = session == null ? null : (String) session.getAttribute(SESSION_STATE_KEY);
        if (session != null) {
            session.removeAttribute(SESSION_STATE_KEY);
        }
        if (expectedState == null || !constantTimeEquals(expectedState, state)) {
            WebSession.flash(req, "Invalid OAuth state. Please try again.");
            resp.sendRedirect(req.getContextPath() + "/login");
            return;
        }

        String code = trim(req.getParameter("code"));
        if (code.isEmpty()) {
            WebSession.flash(req, "Google sign-in failed: missing authorization code.");
            resp.sendRedirect(req.getContextPath() + "/login");
            return;
        }

        try {
            GoogleOAuthService.GoogleProfile profile = oauth.exchangeCode(code, buildRedirectUri(req));

            String mode = session == null ? null : (String) session.getAttribute(SESSION_MODE_KEY);
            if (session != null) session.removeAttribute(SESSION_MODE_KEY);

            RegisterServlet.PendingRegistration pending = null;
            if (session != null) {
                Object o = session.getAttribute(RegisterServlet.SESSION_PENDING_REG);
                if (o instanceof RegisterServlet.PendingRegistration p) pending = p;
                session.removeAttribute(RegisterServlet.SESSION_PENDING_REG);
            }

            if ("register".equals(mode) && pending != null) {
                String verifiedEmail = InputValidator.normalizeEmail(profile.email());

                // Defensive: another account may have been created in the
                // meantime. Re-check before insert.
                if (services(req).userService().findByEmail(verifiedEmail).isPresent()) {
                    WebSession.flash(req, "An account with this email already exists. Please sign in.");
                    resp.sendRedirect(req.getContextPath() + "/login");
                    return;
                }

                User created = services(req).userService().register(
                        pending.username(), verifiedEmail, pending.password());
                WebSession.login(req, created);
                services(req).auditService().record(created.getUserId(), "REGISTER",
                        "oauth=google_verified user=" + created.getUsername()
                                + " email=" + verifiedEmail
                                + " ip=" + req.getRemoteAddr());
                WebSession.flash(req, "Welcome, " + created.getUsername() + "!");
                resp.sendRedirect(req.getContextPath() + "/home");
                return;
            }

            User user = services(req).userService().loginOrRegisterGoogle(profile.email(), profile.name());
            WebSession.login(req, user);
            services(req).auditService().record(user.getUserId(), "LOGIN_OK",
                    "oauth=google email=" + profile.email() + " ip=" + req.getRemoteAddr());
            resp.sendRedirect(req.getContextPath() + "/home");
        } catch (com.expensetracker.exception.AuthenticationException ex) {
            // Most commonly: account doesn't exist yet. Send them to /register
            // where they can pick a username + password and verify via Google.
            services(req).auditService().record(null, "LOGIN_FAIL",
                    "oauth=google ip=" + req.getRemoteAddr() + " err=" + ex.getMessage());
            WebSession.flash(req, "No account exists for this Google email. Please register first.");
            resp.sendRedirect(req.getContextPath() + "/register");
        } catch (InvalidInputException ex) {
            req.getServletContext().log("[auth] google oauth invalid input: " + ex.getMessage());
            services(req).auditService().record(null, "REGISTER_FAIL",
                    "oauth=google ip=" + req.getRemoteAddr() + " err=" + ex.getMessage());
            WebSession.flash(req, ex.getMessage());
            resp.sendRedirect(req.getContextPath() + "/register");
        } catch (Exception ex) {
            req.getServletContext().log("[auth] google oauth callback failed", ex);
            services(req).auditService().record(null, "LOGIN_FAIL",
                    "oauth=google ip=" + req.getRemoteAddr() + " err=" + ex.getClass().getSimpleName());
            WebSession.flash(req, "Google sign-in failed. Please try again.");
            resp.sendRedirect(req.getContextPath() + "/login");
        }
    }

    private static String buildRedirectUri(HttpServletRequest req) {
        StringBuilder out = new StringBuilder();
        out.append(req.getScheme()).append("://").append(req.getServerName());
        if (!("http".equalsIgnoreCase(req.getScheme()) && req.getServerPort() == 80)
                && !("https".equalsIgnoreCase(req.getScheme()) && req.getServerPort() == 443)) {
            out.append(':').append(req.getServerPort());
        }
        out.append(req.getContextPath()).append("/oauth/google/callback");
        return out.toString();
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        if (a.length() != b.length()) return false;
        int diff = 0;
        for (int i = 0; i < a.length(); i++) {
            diff |= a.charAt(i) ^ b.charAt(i);
        }
        return diff == 0;
    }
}

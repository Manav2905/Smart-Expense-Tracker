package com.expensetracker.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Password reset flow.
 *
 * Endpoints:
 *   GET  /forgot           : form to enter email
 *   POST /forgot           : looks up user, generates a token, and sends a
 *                            neutral response (no token/link is rendered)
 *   GET  /reset?token=...  : new-password form (only if the token is valid)
 *   POST /reset            : consumes token, sets the new password
 *
 * Privacy: we ALWAYS show the same "if your email is registered, a reset
 * link has been generated" message on POST /forgot regardless of whether
 * the email matched. That denies an attacker the ability to enumerate
 * which emails have accounts.
 */
@WebServlet({"/forgot", "/reset"})
public class PasswordResetServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String path = req.getServletPath();
        if ("/forgot".equals(path)) {
            req.setAttribute("flash", WebSession.consumeFlash(req));
            render(req, resp, "forgot");
            return;
        }

        // /reset
        String token = req.getParameter("token");
        Optional<Integer> userId = services(req).passwordResetService().peek(token);
        if (userId.isEmpty()) {
            req.setAttribute("error", "This reset link is invalid or has expired.");
            render(req, resp, "reset_invalid");
            return;
        }
        req.setAttribute("token", token);
        render(req, resp, "reset");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String path = req.getServletPath();
        if ("/forgot".equals(path)) {
            handleForgot(req, resp);
        } else {
            handleReset(req, resp);
        }
    }

    private void handleForgot(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String email = trim(req.getParameter("email"));

        // Always show the neutral confirmation, even when the email is unknown.
        req.setAttribute("info",
                "If an account exists for that email, a reset link has been generated.");

        safely(req, resp, () -> {
            Optional<String> token = services(req).passwordResetService().requestToken(email);
            services(req).auditService().record(null, "PWD_RESET_REQ",
                    "email=" + email + " match=" + token.isPresent() + " ip=" + req.getRemoteAddr());

            if (token.isPresent() && services(req).emailService().isEnabled()) {
                services(req).userService().findByEmail(email).ifPresent(user -> {
                    try {
                        String resetUrl = buildResetUrl(req, token.get());
                        services(req).emailService().sendPasswordResetEmail(
                                user.getEmail(),
                                resetUrl,
                                com.expensetracker.service.PasswordResetService.TOKEN_TTL.toMinutes());
                        services(req).auditService().record(user.getUserId(), "PWD_RESET_EMAIL_SENT",
                                "ip=" + req.getRemoteAddr());
                    } catch (Exception ex) {
                        req.getServletContext().log("[auth] failed to send reset email", ex);
                    }
                });
            }
        });

        render(req, resp, "forgot");
    }

    private void handleReset(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String token       = req.getParameter("token");
        String newPassword = req.getParameter("password");

        safely(req, resp, () -> {
            int userId = services(req).passwordResetService().resetWithToken(token, newPassword);
            services(req).auditService().record(userId, "PWD_RESET_DONE",
                    "ip=" + req.getRemoteAddr());
        });

        if (req.getAttribute("error") != null) {
            req.setAttribute("token", token);
            render(req, resp, "reset");
            return;
        }

        WebSession.flash(req, "Password updated. Please log in.");
        resp.sendRedirect(req.getContextPath() + "/login");
    }

    private static String buildResetUrl(HttpServletRequest req, String token) {
        StringBuilder base = new StringBuilder();
        base.append(req.getScheme())
                .append("://")
                .append(req.getServerName());
        if (!("http".equalsIgnoreCase(req.getScheme()) && req.getServerPort() == 80)
                && !("https".equalsIgnoreCase(req.getScheme()) && req.getServerPort() == 443)) {
            base.append(':').append(req.getServerPort());
        }
        base.append(req.getContextPath())
                .append("/reset?token=")
                .append(URLEncoder.encode(token, StandardCharsets.UTF_8));
        return base.toString();
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }
}

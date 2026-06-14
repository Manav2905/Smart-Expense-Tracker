package com.expensetracker.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * POST-only /logout. GET would let a CSRF attacker log you out via a stray
 * &lt;img&gt; tag; keeping it POST sidesteps that even though it costs us a tiny
 * form on the page.
 */
@WebServlet("/logout")
public class LogoutServlet extends BaseServlet {

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        com.expensetracker.model.User u = WebSession.currentUser(req);
        if (u != null) {
            Services.of(req).auditService().record(u.getUserId(), "LOGOUT",
                    "ip=" + req.getRemoteAddr());
        }
        WebSession.logout(req);
        WebSession.flash(req, "Logged out.");
        resp.sendRedirect(req.getContextPath() + "/login");
    }
}

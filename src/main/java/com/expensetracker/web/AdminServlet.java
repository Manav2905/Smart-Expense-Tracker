package com.expensetracker.web;

import com.expensetracker.model.AuditEvent;
import com.expensetracker.model.User;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.List;

/**
 * Admin console - guards on isAdmin() and shows:
 *   GET  /admin           : list of all users + recent audit log
 *   POST /admin/toggle    : flip another user's admin flag
 *
 * The admin check lives right inside the servlet because we only have one
 * admin endpoint family; a real app would use a filter for the whole /admin/*
 * branch. Doing it here keeps the wiring small without compromising security
 * (every code path returns 403 before touching the service tier).
 */
@WebServlet({"/admin", "/admin/toggle"})
public class AdminServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        if (!requireAdmin(req, resp)) return;

        safely(req, resp, () -> {
            List<User> users = services(req).userService().listAll();
            List<AuditEvent> log = services(req).auditService().recent(100);
            req.setAttribute("users", users);
            req.setAttribute("auditLog", log);
        });

        req.setAttribute("flash", WebSession.consumeFlash(req));
        render(req, resp, "admin");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        if (!requireAdmin(req, resp)) return;

        User me = currentUser(req);
        int targetId = parseInt(req.getParameter("userId"));
        boolean makeAdmin = "1".equals(req.getParameter("admin"));

        if (targetId == me.getUserId()) {
            // Self-demotion would lock the only admin out; block it.
            WebSession.flash(req, "You cannot change your own admin flag here.");
            resp.sendRedirect(req.getContextPath() + "/admin");
            return;
        }

        safely(req, resp, () -> {
            services(req).userService().setAdmin(targetId, makeAdmin);
            services(req).auditService().record(me.getUserId(), "ADMIN_TOGGLE",
                    "target=" + targetId + " admin=" + makeAdmin);
        });

        WebSession.flash(req,
                "User " + targetId + (makeAdmin ? " promoted to admin." : " demoted to regular user."));
        resp.sendRedirect(req.getContextPath() + "/admin");
    }

    /** Returns true if the request may proceed; otherwise writes 403 and returns false. */
    private boolean requireAdmin(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        User u = currentUser(req);
        if (u == null || !u.isAdmin()) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN, "Admin only");
            return false;
        }
        return true;
    }

    private static int parseInt(String s) {
        try { return Integer.parseInt(s); } catch (Exception e) { return -1; }
    }
}

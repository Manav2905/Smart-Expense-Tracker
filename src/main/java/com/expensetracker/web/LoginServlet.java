package com.expensetracker.web;

import com.expensetracker.model.User;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * GET  /login : render the login form
 * POST /login : authenticate and redirect to /home (or back to /login on error)
 */
@WebServlet("/login")
public class LoginServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        // If already logged in, skip the form.
        if (currentUser(req) != null) {
            resp.sendRedirect(req.getContextPath() + "/home");
            return;
        }
        req.setAttribute("flash", WebSession.consumeFlash(req));
        render(req, resp, "login");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        String username = trimOrEmpty(req.getParameter("username"));
        String password = trimOrEmpty(req.getParameter("password"));

        safely(req, resp, () -> {
            User u = services(req).userService().login(username, password);
            WebSession.login(req, u);
            services(req).auditService().record(u.getUserId(), "LOGIN_OK", "ip=" + req.getRemoteAddr());
        });

        if (req.getAttribute("error") != null) {
            services(req).auditService().record(null, "LOGIN_FAIL",
                    "user=" + username + " ip=" + req.getRemoteAddr());
            // Preserve typed username so the user doesn't lose context.
            req.setAttribute("username", username);
            render(req, resp, "login");
            return;
        }

        resp.sendRedirect(req.getContextPath() + "/home");
    }

    private static String trimOrEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}

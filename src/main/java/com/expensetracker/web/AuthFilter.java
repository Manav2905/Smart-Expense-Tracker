package com.expensetracker.web;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Set;

/**
 * Lets anonymous visitors hit only the public pages (login, register, static
 * assets). Everything else gets bounced to /login with a flash message.
 *
 * Implemented as a filter rather than a check inside every servlet because
 * "did the user authenticate?" is a cross-cutting concern that's easy to
 * forget once on the way to deployment.
 */
@WebFilter("/*")
public class AuthFilter implements Filter {

    private static final Set<String> PUBLIC_PATHS = Set.of(
            "/login", "/register", "/", "/index.jsp", "/favicon.ico",
            "/forgot", "/reset", "/oauth/google/start", "/oauth/google/callback");

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req  = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        String path = req.getRequestURI().substring(req.getContextPath().length());

        if (isPublic(path) || WebSession.currentUser(req) != null) {
            chain.doFilter(request, response);
            return;
        }

        WebSession.flash(req, "Please log in to continue.");
        resp.sendRedirect(req.getContextPath() + "/login");
    }

    private static boolean isPublic(String path) {
        if (PUBLIC_PATHS.contains(path)) return true;
        return path.startsWith("/static/");
    }
}

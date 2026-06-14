package com.expensetracker.web;

import com.expensetracker.exception.ExpenseTrackerException;
import com.expensetracker.model.User;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * Common bits shared by every servlet in this app:
 *   - render(): forward to a JSP under /WEB-INF/views/
 *   - services(): typed access to the wired-up service tier
 *   - currentUser(): pulls the logged-in user from the session
 *   - exception handling boundary that mirrors the console UI's safely()
 *
 * Servlets extend this so request handlers stay focused on the page logic.
 */
public abstract class BaseServlet extends HttpServlet {

    protected Services services(HttpServletRequest req) {
        return Services.of(req);
    }

    protected User currentUser(HttpServletRequest req) {
        return WebSession.currentUser(req);
    }

    /** Forward to a JSP. The view path is relative to /WEB-INF/views/. */
    protected void render(HttpServletRequest req, HttpServletResponse resp, String viewName)
            throws ServletException, IOException {
        String path = "/WEB-INF/views/" + viewName + ".jsp";
        req.getRequestDispatcher(path).forward(req, resp);
    }

    /**
     * Wraps any handler so checked ExpenseTrackerExceptions become a
     * friendly error message attribute, available to the JSP as ${error}.
     */
    protected void safely(HttpServletRequest req, HttpServletResponse resp,
                          Handler handler) throws ServletException, IOException {
        try {
            handler.run();
        } catch (ExpenseTrackerException ex) {
            req.setAttribute("error", ex.getMessage());
            // Let the calling servlet decide which view to re-render \u2014 it
            // does that by calling render() right after safely() returns.
        } catch (RuntimeException ex) {
            req.setAttribute("error", "Unexpected error: " + ex.getMessage());
            ex.printStackTrace();
        }
    }

    @FunctionalInterface
    protected interface Handler {
        void run() throws ExpenseTrackerException;
    }
}

package com.expensetracker.web;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * Internal-only dispatcher: the &lt;error-page&gt; entries in web.xml forward
 * here, and this servlet just renders the shared error.jsp view. Doing it
 * through a servlet (rather than mapping &lt;location&gt; directly at the JSP)
 * means the JSP keeps living under /WEB-INF/views/ where the rest of the
 * views live — there's no public URL for it.
 */
@WebServlet("/internal/error")
public class ErrorPageServlet extends HttpServlet {

    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp)
            throws IOException, jakarta.servlet.ServletException {
        req.getRequestDispatcher("/WEB-INF/views/error.jsp").forward(req, resp);
    }
}

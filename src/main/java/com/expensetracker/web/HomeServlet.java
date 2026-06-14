package com.expensetracker.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * Placeholder landing page after login. Subsequent steps will replace this
 * with the real dashboard (list expenses, add expense, etc.).
 */
@WebServlet("/home")
public class HomeServlet extends BaseServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        req.setAttribute("flash", WebSession.consumeFlash(req));
        render(req, resp, "home");
    }
}

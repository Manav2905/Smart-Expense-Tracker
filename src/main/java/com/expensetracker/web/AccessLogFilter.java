package com.expensetracker.web;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/**
 * Writes one log line per HTTP request, after the response has been produced.
 *
 * Format:  METHOD path -> status (durationMs) user=<username or '-'>
 *
 * This is the "access log" you find in any real web server (nginx, Apache).
 * It's invaluable for spotting slow endpoints, 4xx storms, missing routes,
 * and "who did what" questions during debugging.
 *
 * The filter intentionally never throws: logging is a best-effort side
 * channel and must not break the request pipeline.
 */
@WebFilter("/*")
public class AccessLogFilter implements Filter {

    private static final Logger LOG = LoggerFactory.getLogger(AccessLogFilter.class);

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest  req  = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        long startNanos = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
            String user = "-";
            try {
                if (WebSession.currentUser(req) != null) {
                    user = WebSession.currentUser(req).getUsername();
                }
            } catch (RuntimeException ignored) {
                // Session lookup must never break logging.
            }
            LOG.info("{} {} -> {} ({} ms) user={}",
                    req.getMethod(),
                    req.getRequestURI(),
                    resp.getStatus(),
                    durationMs,
                    user);
        }
    }
}

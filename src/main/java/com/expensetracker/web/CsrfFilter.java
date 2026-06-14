package com.expensetracker.web;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;

/**
 * Cross-Site Request Forgery defense, "synchronizer token" pattern.
 *
 * Why this exists:
 *   Browsers attach the session cookie to ANY request that hits our origin,
 *   including one triggered by a malicious site (e.g. an &lt;img&gt; tag that
 *   secretly POSTs to /expenses). A logged-in victim's cookie rides along
 *   automatically — that's CSRF. The fix is to require a per-session secret
 *   that lives only in our pages, so an attacker's forged form can't include
 *   the correct value.
 *
 * How it works here:
 *   - The first time a session sees the filter, we generate a 32-byte random
 *     token and store it on the session.
 *   - On every request we expose the token via the "csrfToken" request
 *     attribute so JSPs can drop it into a hidden form field.
 *   - On unsafe HTTP methods (POST/PUT/DELETE/PATCH) we require the request
 *     to carry that same token, either as form param "_csrf" or as the
 *     X-CSRF-Token header. Mismatch → 403.
 *   - Login and registration POSTs are exempt: there is no session yet, and
 *     the attacker submitting them gains nothing (the resulting cookie ends
 *     up in the attacker's hidden iframe, not in the victim's browser).
 */
@WebFilter("/*")
public class CsrfFilter implements Filter {

    private static final String SESSION_ATTR = "csrf.token";
    private static final String REQUEST_ATTR = "csrfToken";
    private static final String FORM_FIELD   = "_csrf";
    private static final String HEADER_NAME  = "X-CSRF-Token";

    private static final Set<String> UNSAFE_METHODS =
            Set.of("POST", "PUT", "DELETE", "PATCH");

    /** POSTs that we accept without a token because no session yet exists. */
    private static final Set<String> POST_EXEMPT_PATHS =
            Set.of("/login", "/register", "/forgot");

    private static final SecureRandom RANDOM = new SecureRandom();

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest  req  = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        String token = ensureToken(req);
        req.setAttribute(REQUEST_ATTR, token);

        if (requiresCheck(req)) {
            String submitted = req.getParameter(FORM_FIELD);
            if (submitted == null) submitted = req.getHeader(HEADER_NAME);

            if (submitted == null || !constantTimeEquals(submitted, token)) {
                resp.sendError(HttpServletResponse.SC_FORBIDDEN,
                        "CSRF token missing or invalid");
                return;
            }
        }

        chain.doFilter(request, response);
    }

    /** Creates the session token on first use; returns the existing one otherwise. */
    private static String ensureToken(HttpServletRequest req) {
        HttpSession session = req.getSession(true);
        String token = (String) session.getAttribute(SESSION_ATTR);
        if (token == null) {
            byte[] bytes = new byte[32];
            RANDOM.nextBytes(bytes);
            token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            session.setAttribute(SESSION_ATTR, token);
        }
        return token;
    }

    private static boolean requiresCheck(HttpServletRequest req) {
        if (!UNSAFE_METHODS.contains(req.getMethod())) return false;
        String path = req.getRequestURI().substring(req.getContextPath().length());
        return !POST_EXEMPT_PATHS.contains(path);
    }

    /** Length-safe equality, independent of how Java's String.equals short-circuits. */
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

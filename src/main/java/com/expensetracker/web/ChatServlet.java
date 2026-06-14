package com.expensetracker.web;

import com.expensetracker.model.User;
import com.expensetracker.service.ChatService;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Routes for the chat assistant.
 *
 *   GET  /chat         -> render the chat page (history from session)
 *   POST /chat         -> regular form post (no JS fallback): append answer,
 *                         redirect back to /chat
 *   POST /chat/api     -> JSON endpoint used by the in-page JS; returns
 *                         { "reply": "..." }
 *   POST /chat/clear   -> wipe the conversation
 *
 * History is kept in the user's HttpSession only \u2014 small, simple, and the
 * chat is intentionally ephemeral.
 */
@WebServlet(urlPatterns = {"/chat", "/chat/api", "/chat/clear"})
public class ChatServlet extends BaseServlet {

    private static final String SESSION_KEY = "chat.history";
    private static final String CTX_KEY     = "chat.context";
    private static final int MAX_HISTORY    = 50;  // keep the JSP light

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        req.setAttribute("history", history(req));
        render(req, resp, "chat");
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {

        String path = req.getServletPath();
        if ("/chat/clear".equals(path)) {
            req.getSession().removeAttribute(SESSION_KEY);
            req.getSession().removeAttribute(CTX_KEY);
            resp.sendRedirect(req.getContextPath() + "/chat");
            return;
        }

        boolean isApi = "/chat/api".equals(path);
        User u = currentUser(req);

        String message;
        if (isApi) {
            message = readJsonMessage(req);
        } else {
            message = req.getParameter("message");
        }
        if (message != null) message = message.trim();

        ChatService.ChatContext ctx =
                (ChatService.ChatContext) req.getSession().getAttribute(CTX_KEY);
        if (ctx == null) {
            ctx = new ChatService.ChatContext();
            req.getSession().setAttribute(CTX_KEY, ctx);
        }

        String reply;
        List<String> followUps = Collections.emptyList();
        if (message == null || message.isEmpty()) {
            reply = "Type a question and I'll do my best.";
        } else {
            reply = services(req).chatService().answer(u.getUserId(), message, ctx);
            followUps = suggestFollowUps(message, ctx);
        }

        List<Turn> hist = history(req);
        if (message != null && !message.isEmpty()) {
            hist.add(new Turn("user", message));
        }
        hist.add(new Turn("bot", reply, followUps));
        trim(hist);
        req.getSession().setAttribute(SESSION_KEY, hist);

        if (isApi) {
            writeJsonReply(resp, reply, followUps);
        } else {
            resp.sendRedirect(req.getContextPath() + "/chat");
        }
    }

    // -------------------------------------------------------------- helpers

    @SuppressWarnings("unchecked")
    private static List<Turn> history(HttpServletRequest req) {
        Object o = req.getSession().getAttribute(SESSION_KEY);
        if (o instanceof List<?>) return (List<Turn>) o;
        return new ArrayList<>();
    }

    private static void trim(List<Turn> hist) {
        while (hist.size() > MAX_HISTORY) hist.remove(0);
    }

    private static String readJsonMessage(HttpServletRequest req) throws IOException {
        StringBuilder body = new StringBuilder();
        try (BufferedReader r = req.getReader()) {
            String line;
            while ((line = r.readLine()) != null) body.append(line);
        }
        // Tiny ad-hoc JSON peek so we don't pull in a JSON library:
        // looks for "message":"..." with simple escape handling.
        String s = body.toString();
        int i = s.indexOf("\"message\"");
        if (i < 0) return null;
        int colon = s.indexOf(':', i);
        if (colon < 0) return null;
        int start = s.indexOf('"', colon + 1);
        if (start < 0) return null;
        StringBuilder out = new StringBuilder();
        boolean esc = false;
        for (int k = start + 1; k < s.length(); k++) {
            char c = s.charAt(k);
            if (esc) {
                switch (c) {
                    case 'n' -> out.append('\n');
                    case 't' -> out.append('\t');
                    case 'r' -> out.append('\r');
                    case '\\' -> out.append('\\');
                    case '"' -> out.append('"');
                    case '/' -> out.append('/');
                    default -> out.append(c);
                }
                esc = false;
            } else if (c == '\\') {
                esc = true;
            } else if (c == '"') {
                return out.toString();
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

        private static void writeJsonReply(HttpServletResponse resp, String reply, List<String> followUps) throws IOException {
        resp.setContentType("application/json;charset=UTF-8");
        StringBuilder sb = new StringBuilder(256);
        sb.append("{\"reply\":\"").append(escape(reply)).append("\",\"followUps\":[");
        if (followUps != null) {
            for (int i = 0; i < followUps.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append('"').append(escape(followUps.get(i))).append('"');
            }
        }
        sb.append("]}");
        resp.getWriter().write(sb.toString());
    }

        private static List<String> suggestFollowUps(String message, ChatService.ChatContext ctx) {
        String intent = ctx == null ? null : ctx.getLastIntent();
        if (intent == null || intent.isBlank()) {
            return Arrays.asList(
                "How much did I spend this month?",
                "Am I over budget?",
                "How much can I afford to spend the rest of the month?"
            );
        }

        return switch (intent) {
            case "budget" -> Arrays.asList(
                "Which category is over budget?",
                "How much can I still spend this month?",
                "How can I save more this month?"
            );
            case "spend", "top-categories", "list", "breakdown", "recent" -> Arrays.asList(
                "Compare this month vs last month",
                "What is my biggest expense this month?",
                "What is my average daily spend?"
            );
            case "afford", "forecast", "average", "compare" -> Arrays.asList(
                "Am I over budget?",
                "What did I spend in the last 7 days?",
                "Show my recurring expenses"
            );
            case "loan", "loan-health", "prepay" -> Arrays.asList(
                "How much total EMI am I paying?",
                "What is my total outstanding loan?",
                "How much interest can I save by prepaying?"
            );
            case "ledger", "overdue" -> Arrays.asList(
                "Who owes me money?",
                "Who is overdue?",
                "What do I owe others?"
            );
            case "investments", "best-worst-holding" -> Arrays.asList(
                "What is my best and worst holding?",
                "What is my net gain in investments?",
                "Should I rebalance my portfolio?"
            );
            case "recurring", "duplicates" -> Arrays.asList(
                "Show my recurring expenses",
                "How much did I spend this month?",
                "How can I save more this month?"
            );
            default -> Arrays.asList(
                "How much did I spend this month?",
                "Am I over budget?",
                "Show my investment portfolio summary"
            );
        };
        }

    private static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"'  -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default   -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.toString();
    }

    /** Single chat turn. Public getters so the JSP EL can render it. */
    public static class Turn implements java.io.Serializable {
        private static final long serialVersionUID = 1L;

        private final String role; // "user" | "bot"
        private final String text;
        private final List<String> followUps;

        public Turn(String role, String text) {
            this(role, text, Collections.emptyList());
        }

        public Turn(String role, String text, List<String> followUps) {
            this.role = role;
            this.text = text;
            this.followUps = followUps == null ? Collections.emptyList() : new ArrayList<>(followUps);
        }

        public String getRole() { return role; }
        public String getText() { return text; }
        public List<String> getFollowUps() { return followUps; }
    }
}

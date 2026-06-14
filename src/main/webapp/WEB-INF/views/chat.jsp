<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c"  uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<c:set var="pageTitle" value="Assistant" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="assistant-page">
    <div class="chat-shell">

    <div class="chat-window ${empty history ? 'has-suggestions' : ''}" id="chatWindow">
        <c:choose>
            <c:when test="${empty history}">
                <div class="chat-empty">
                    <p class="chat-empty-lead"><strong>This is your AI assistant; ask anything about your money, or try one of these to get started.</strong></p>

                    <div class="chip-group">
                        <span class="chip-group-label">Spending</span>
                        <div class="chip-row">
                            <button type="button" class="chip" data-q="How much did I spend this month?">This month</button>
                            <button type="button" class="chip" data-q="Predict my spending for this entire month">Predict month</button>
                            <button type="button" class="chip" data-q="How much can I afford to spend the rest of the month?">Afford rest of month</button>
                            <button type="button" class="chip" data-q="Compare this month vs last month">Compare months</button>
                            <button type="button" class="chip" data-q="What is my biggest expense this month?">Biggest expense</button>
                            <button type="button" class="chip" data-q="What is my average daily spend?">Avg daily spend</button>
                            <button type="button" class="chip" data-q="What did I spend in the last 7 days?">Last 7 days</button>
                            <button type="button" class="chip" data-q="Give me a full breakdown of this month">Full breakdown</button>
                            <button type="button" class="chip" data-q="Show my recurring expenses">Recurring</button>
                            <button type="button" class="chip" data-q="Find duplicate expenses">Find duplicates</button>
                        </div>
                    </div>

                    <div class="chip-group">
                        <span class="chip-group-label">Budgets &amp; goals</span>
                        <div class="chip-row">
                            <button type="button" class="chip" data-q="Am I over budget?">Am I over budget?</button>
                            <button type="button" class="chip" data-q="How can I save more?">How can I save more?</button>
                            <button type="button" class="chip" data-q="Save 50000 by December">Set a savings goal</button>
                            <button type="button" class="chip" data-q="Give me a weekly digest">Weekly digest</button>
                        </div>
                    </div>

                    <div class="chip-group">
                        <span class="chip-group-label">Loans &amp; people</span>
                        <div class="chip-row">
                            <button type="button" class="chip" data-q="Loan summary">Loan summary</button>
                            <button type="button" class="chip" data-q="Who owes me money?">Who owes me</button>
                            <button type="button" class="chip" data-q="Who is overdue?">Overdue</button>
                        </div>
                    </div>

                    <div class="chip-group">
                        <span class="chip-group-label">Investments</span>
                        <div class="chip-row">
                            <button type="button" class="chip" data-q="How is my investment portfolio doing?">Portfolio</button>
                            <button type="button" class="chip" data-q="Best and worst holding">Best / worst holding</button>
                        </div>
                    </div>
                </div>
            </c:when>
            <c:otherwise>
                <c:forEach var="t" items="${history}">
                    <div class="chat-row ${t.role}">
                        <div class="chat-bubble">${fn:escapeXml(t.text)}</div>
                    </div>
                    <c:if test="${t.role eq 'bot' and not empty t.followUps}">
                        <div class="chat-row bot chat-followups-row">
                            <div class="chat-followups">
                                <c:forEach var="q" items="${t.followUps}">
                                    <button type="button" class="chip" data-q="${fn:escapeXml(q)}">${fn:escapeXml(q)}</button>
                                </c:forEach>
                            </div>
                        </div>
                    </c:if>
                </c:forEach>
            </c:otherwise>
        </c:choose>
    </div>

    <form id="chatForm" method="post" action="${ctx}/chat" class="chat-composer" autocomplete="off">
        <input type="hidden" name="_csrf" value="${csrfToken}">
        <input type="text" id="chatInput" name="message" placeholder="Ask about your money..." required>
        <button type="submit" class="btn">Send</button>
    </form>

    <form method="post" action="${ctx}/chat/clear" class="chat-clear" data-confirm="Clear the conversation?">
        <input type="hidden" name="_csrf" value="${csrfToken}">
        <button type="submit" class="linklike">Clear conversation</button>
    </form>

    </div>
</section>

<script>
    (function () {
        var win   = document.getElementById('chatWindow');
        var form  = document.getElementById('chatForm');
        var input = document.getElementById('chatInput');
        var ctxPath = '${ctx}';
        var csrf    = '${csrfToken}';

        function scrollDown() { win.scrollTop = win.scrollHeight; }
        function escapeHtml(s) {
            return s.replace(/&/g, '&amp;')
                    .replace(/</g, '&lt;')
                    .replace(/>/g, '&gt;')
                    .replace(/"/g, '&quot;');
        }
        function addBubble(role, text) {
            var empty = win.querySelector('.chat-empty');
            if (empty) empty.remove();
            var row = document.createElement('div');
            row.className = 'chat-row ' + role;
            var bub = document.createElement('div');
            bub.className = 'chat-bubble';
            bub.innerHTML = escapeHtml(text);
            row.appendChild(bub);
            win.appendChild(row);
            scrollDown();
            return bub;
        }

        function addFollowUps(afterBubble, followUps) {
            if (!afterBubble || !Array.isArray(followUps) || followUps.length === 0) return;

            var row = document.createElement('div');
            row.className = 'chat-row bot chat-followups-row';

            var box = document.createElement('div');
            box.className = 'chat-followups';

            for (var i = 0; i < followUps.length; i++) {
                var q = (followUps[i] || '').trim();
                if (!q) continue;
                var b = document.createElement('button');
                b.type = 'button';
                b.className = 'chip';
                b.dataset.q = q;
                b.textContent = q;
                box.appendChild(b);
            }

            if (!box.childNodes.length) return;
            row.appendChild(box);
            afterBubble.parentNode.insertAdjacentElement('afterend', row);
            scrollDown();
        }

        // Suggestion chips fill the input.
        win.addEventListener('click', function (e) {
            var b = e.target.closest('.chip');
            if (!b) return;
            input.value = b.dataset.q || b.textContent;
            input.focus();
        });

        form.addEventListener('submit', function (e) {
            e.preventDefault();
            var msg = input.value.trim();
            if (!msg) return;
            // Switch window from suggestion-display mode to fixed-height scroll mode
            win.classList.remove('has-suggestions');
            addBubble('user', msg);
            input.value = '';
            var pending = addBubble('bot', '\u2026');

            fetch(ctxPath + '/chat/api', {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json',
                    'X-CSRF-Token': csrf
                },
                body: JSON.stringify({ message: msg })
            }).then(function (r) {
                if (!r.ok) throw new Error('HTTP ' + r.status);
                return r.json();
            }).then(function (data) {
                pending.textContent = data.reply || '(no reply)';
                addFollowUps(pending, data.followUps || []);
                scrollDown();
            }).catch(function () {
                pending.textContent = 'Sorry, I could not reach the server.';
            });
        });

        // Keep the first suggestion group visible on initial load.
        if (win.querySelector('.chat-empty')) {
            win.scrollTop = 0;
        } else {
            scrollDown();
        }
        input.focus();
    })();
</script>

<%@ include file="_footer.jspf" %>

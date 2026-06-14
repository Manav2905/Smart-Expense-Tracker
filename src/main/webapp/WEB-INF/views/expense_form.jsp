<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="${isEdit ? 'Edit expense' : 'Add expense'}" scope="request"/>
<%@ include file="_header.jspf" %>

<h1>${isEdit ? 'Edit expense' : 'Add expense'}</h1>

<c:set var="formAction"
       value="${pageContext.request.contextPath}/expenses/${isEdit ? 'edit' : 'new'}"/>
<c:if test="${isEdit}">
    <c:set var="formAction" value="${formAction}?id=${expense.expenseId}"/>
</c:if>

<form method="post" action="${formAction}" class="stacked">
    <input type="hidden" name="_csrf" value="${csrfToken}">
    <label>
        Description
        <input type="text" id="description" name="description"
               value="${description}" required maxlength="255" autofocus>
    </label>

    <c:if test="${not isEdit}">
        <p class="muted">
            <button type="button" id="suggestBtn" class="linklike">
                Suggest category from description
            </button>
            <span id="suggestResult"></span>
        </p>
    </c:if>

    <label>
        Amount
        <input type="number" name="amount" value="${amount}" step="0.01" min="0.01" required>
    </label>

    <label>
        Date
        <input type="date" name="expenseDate" value="${expenseDate}" required>
    </label>

    <label>
        Category
        <select id="categoryId" name="categoryId" required>
            <option value="">-- choose --</option>
            <c:forEach var="cat" items="${categories}">
                <option value="${cat.categoryId}"
                        <c:if test="${categoryId eq cat.categoryId}">selected</c:if>>
                    <c:out value="${cat.name}"/>
                </option>
            </c:forEach>
        </select>
    </label>

    <c:if test="${not isEdit}">
        <%-- Recurring toggle. When checked we save a rule instead of a one-off
             expense; the scheduler then creates an Expense on each due date. --%>
        <label class="checkbox">
            <input type="checkbox" id="recurringToggle" name="recurring" value="on"
                   <c:if test="${recurring eq 'on'}">checked</c:if>>
            Repeat this expense automatically
        </label>

        <div id="recurringFields" style="display:none; padding:0.75rem 1rem; border:1px dashed var(--border, #ccc); border-radius:6px; margin-top:0.5rem;">
            <p class="muted" style="margin-top:0;">
                We'll add this expense automatically on each due date. The
                description, amount and category above are reused every time.
            </p>
            <label>
                Repeats
                <select name="cadence">
                    <c:set var="cad" value="${empty cadence ? 'MONTHLY' : cadence}"/>
                    <option value="DAILY"   <c:if test="${cad eq 'DAILY'}">selected</c:if>>Daily</option>
                    <option value="WEEKLY"  <c:if test="${cad eq 'WEEKLY'}">selected</c:if>>Weekly</option>
                    <option value="MONTHLY" <c:if test="${cad eq 'MONTHLY'}">selected</c:if>>Monthly</option>
                </select>
            </label>
            <label>
                First due date
                <input type="date" name="firstDue"
                       value="${empty firstDue ? expenseDate : firstDue}">
            </label>
        </div>
    </c:if>

    <div>
        <button type="submit">${isEdit ? 'Save' : 'Add'}</button>
        <a href="${pageContext.request.contextPath}/expenses">Cancel</a>
    </div>
</form>

<c:if test="${not isEdit}">
    <script>
        (function () {
            var cb  = document.getElementById('recurringToggle');
            var box = document.getElementById('recurringFields');
            if (!cb || !box) return;
            function sync() { box.style.display = cb.checked ? 'block' : 'none'; }
            cb.addEventListener('change', sync);
            sync();
        })();
    </script>
</c:if>

<c:if test="${not isEdit}">
    <%-- Inline JS: ask the server for an AI suggestion, then preselect the
         matching <option> in the categories dropdown. --%>
    <script>
        (function () {
            var btn = document.getElementById('suggestBtn');
            if (!btn) return;
            var descEl   = document.getElementById('description');
            var catEl    = document.getElementById('categoryId');
            var resultEl = document.getElementById('suggestResult');

            btn.addEventListener('click', function () {
                var d = (descEl.value || '').trim();
                if (!d) {
                    resultEl.textContent = ' (type a description first)';
                    return;
                }
                resultEl.textContent = ' thinking...';
                var url = '${pageContext.request.contextPath}/expenses/suggest?description='
                        + encodeURIComponent(d);
                fetch(url, { credentials: 'same-origin' })
                    .then(function (r) { return r.json(); })
                    .then(function (json) {
                        if (!json || !json.category) {
                            resultEl.textContent = ' no guess yet \u2014 pick one manually';
                            return;
                        }
                        // Find the option by visible text (case-insensitive).
                        var wanted = json.category.toLowerCase();
                        var matched = false;
                        for (var i = 0; i < catEl.options.length; i++) {
                            if (catEl.options[i].text.toLowerCase() === wanted) {
                                catEl.selectedIndex = i;
                                matched = true;
                                break;
                            }
                        }
                        var pct = Math.round((json.confidence || 0) * 100);
                        resultEl.textContent = matched
                            ? ' AI: ' + json.category + ' (' + pct + '%)'
                            : ' AI suggested "' + json.category + '" but it is not in the list';
                    })
                    .catch(function () {
                        resultEl.textContent = ' suggestion unavailable';
                    });
            });
        })();
    </script>
</c:if>

<%@ include file="_footer.jspf" %>

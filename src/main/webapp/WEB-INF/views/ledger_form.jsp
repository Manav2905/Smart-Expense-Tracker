<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="${empty entry.ledgerId ? 'Add ledger entry' : 'Edit ledger entry'}" scope="request"/>
<c:set var="mainNarrow" value="true" scope="request"/>
<%@ include file="_header.jspf" %>

<h1>${empty entry.ledgerId ? 'Add ledger entry' : 'Edit ledger entry'}</h1>
<p class="muted">
    Record money you gave to or took from another person. You can mark it as
    settled later from the ledger page.
</p>

<form method="post" action="${ctx}/ledger/save" class="stacked">
    <input type="hidden" name="_csrf" value="${csrfToken}">
    <c:if test="${not empty entry.ledgerId}">
        <input type="hidden" name="ledgerId" value="${entry.ledgerId}">
    </c:if>

    <label>
        Person name
        <input type="text" name="personName" required maxlength="120"
               value="<c:out value='${entry.personName}'/>"
               placeholder="e.g. Rahul">
    </label>

    <label>
        Amount (&#8377;)
        <input type="number" name="amount" step="0.01" min="0.01" required
               value="${entry.amount}">
    </label>

    <label>
        Type
        <select name="direction" required>
            <option value="">-- pick one --</option>
            <c:forEach var="d" items="${directions}">
                <option value="${d}" ${entry.direction == d ? 'selected' : ''}>${d.label()}</option>
            </c:forEach>
        </select>
    </label>

    <label>
        When this happened
        <small class="muted" style="display:block; font-weight:400;">
            The date you actually gave or took the money.
        </small>
        <input type="date" name="txnDate" required
               value="${empty entry.txnDate ? today : entry.txnDate}">
    </label>

    <label>
        Return by <span class="muted" style="font-weight:400;">(optional)</span>
        <small class="muted" style="display:block; font-weight:400;">
            When you (or they) should return the money. Leave blank if there's no fixed date.
        </small>
        <input type="date" name="dueDate"
               value="<c:out value='${entry.dueDate}'/>">
    </label>

    <label>
        Note (optional)
        <textarea name="note" maxlength="500"
                  placeholder="What was it for?"><c:out value='${entry.note}'/></textarea>
    </label>

    <div class="action-bar" style="margin-top:1rem;">
        <button type="submit">${empty entry.ledgerId ? 'Add entry' : 'Save changes'}</button>
        <a class="btn ghost" href="${ctx}/ledger">Cancel</a>
    </div>
</form>

<%@ include file="_footer.jspf" %>

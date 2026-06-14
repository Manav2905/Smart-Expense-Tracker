<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c"   uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<c:set var="pageTitle" value="People ledger" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>People ledger</h1>
    <p>Track money you've lent out and money you owe. Mark each one as settled when it's done.</p>
</section>

<%-- ============================ summary cards ============================ --%>
<div class="card-grid" style="margin-top:0.25rem;">
    <div class="card" style="cursor:default;">
        <span class="card-icon" style="background:var(--success-soft); color:var(--success-text);">
            <svg class="icon" viewBox="0 0 24 24"><use href="#i-wallet"/></svg>
        </span>
        <span class="card-title">To receive</span>
        <span class="card-sub">
            <strong style="font-size:1.25rem; color:var(--success-text);">
                &#8377;&nbsp;<fmt:formatNumber value="${summary.receivableTotal}" type="number"
                                  minFractionDigits="2" maxFractionDigits="2"/>
            </strong>
        </span>
    </div>
    <div class="card" style="cursor:default;">
        <span class="card-icon" style="background:var(--danger-soft); color:var(--danger-text);">
            <svg class="icon" viewBox="0 0 24 24"><use href="#i-wallet"/></svg>
        </span>
        <span class="card-title">To give</span>
        <span class="card-sub">
            <strong style="font-size:1.25rem; color:var(--danger-text);">
                &#8377;&nbsp;<fmt:formatNumber value="${summary.payableTotal}" type="number"
                                  minFractionDigits="2" maxFractionDigits="2"/>
            </strong>
        </span>
    </div>
    <div class="card" style="cursor:default;">
        <span class="card-icon"
              style="background:${summary.inFavour ? 'var(--success-soft)' : 'var(--warn-soft)'};
                     color:${summary.inFavour ? 'var(--success-text)' : 'var(--warn-text)'};">
            <svg class="icon" viewBox="0 0 24 24"><use href="#i-target"/></svg>
        </span>
        <span class="card-title">Net balance</span>
        <span class="card-sub">
            <strong style="font-size:1.25rem;
                           color:${summary.inFavour ? 'var(--success-text)' : 'var(--danger-text)'};">
                &#8377;&nbsp;<fmt:formatNumber value="${summary.netBalance}" type="number"
                                  minFractionDigits="2" maxFractionDigits="2"/>
            </strong>
            <br><span class="muted">${summary.inFavour ? 'others owe you' : 'you owe others'}</span>
        </span>
    </div>
</div>

<%-- ================================ actions =============================== --%>
<div class="action-bar">
    <a class="btn" href="${ctx}/ledger/new">
        <svg class="icon" viewBox="0 0 24 24"><use href="#i-plus"/></svg> Add new entry
    </a>
</div>

<%-- ================================ filter ================================ --%>
<form method="get" action="${ctx}/ledger" class="filter-bar">
    <div>
        <label>Type</label>
        <select name="direction">
            <option value="">All</option>
            <option value="GIVE" ${filter.direction == 'GIVE' ? 'selected' : ''}>To receive (I gave)</option>
            <option value="TAKE" ${filter.direction == 'TAKE' ? 'selected' : ''}>To pay (I took)</option>
        </select>
    </div>
    <div>
        <label>Status</label>
        <select name="status">
            <option value="">All</option>
            <option value="PENDING" ${filter.status == 'PENDING' ? 'selected' : ''}>Pending</option>
            <option value="SETTLED" ${filter.status == 'SETTLED' ? 'selected' : ''}>Settled</option>
        </select>
    </div>
    <div>
        <label>Person</label>
        <input type="text" name="person" value="<c:out value='${filter.person}'/>"
               placeholder="e.g. Rahul" maxlength="120">
    </div>
    <div>
        <label title="Show entries that happened on or after this date">Happened since</label>
        <input type="date" name="happenedSince" value="${filter.happenedSince}">
    </div>
    <div>
        <label title="Show pending entries due on or before this date (handy for finding overdue)">Due by</label>
        <input type="date" name="dueBy" value="${filter.dueBy}">
    </div>
    <div>
        <label>Search</label>
        <input type="text" name="search" value="<c:out value='${filter.search}'/>"
               placeholder="name or note">
    </div>
    <div>
        <button type="submit">Apply</button>
    </div>
    <c:if test="${not filter['empty']}">
        <div>
            <a class="btn ghost" href="${ctx}/ledger">Clear</a>
        </div>
    </c:if>
</form>

<%-- ================================ table ================================= --%>
<c:choose>
    <c:when test="${empty entries}">
        <p class="muted">No ledger entries match. Try widening the filter or
            <a href="${ctx}/ledger/new">add a new one</a>.</p>
    </c:when>
    <c:otherwise>
        <div class="table-wrap ledger-table-wrap">
        <table class="ledger-table">
            <thead>
            <tr>
                <th>Person</th>
                <th>Type</th>
                <th class="right">Amount</th>
                <th>Happened on</th>
                <th>Return by</th>
                <th>Note</th>
                <th>Status</th>
                <th>Actions</th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="e" items="${entries}">
                <tr>
                    <td><strong><c:out value="${e.personName}"/></strong></td>
                    <td>
                        <c:choose>
                            <c:when test="${e.give}">
                                <span class="badge ok">To receive</span>
                            </c:when>
                            <c:otherwise>
                                <span class="badge sev-warn">To pay</span>
                            </c:otherwise>
                        </c:choose>
                    </td>
                    <td class="right">
                        <strong style="color:${e.give ? 'var(--success-text)' : 'var(--danger-text)'};">
                            &#8377;&nbsp;<fmt:formatNumber value="${e.amount}" type="number"
                                              minFractionDigits="2" maxFractionDigits="2"/>
                        </strong>
                    </td>
                    <td>${e.txnDate}</td>
                    <td>
                        <c:choose>
                            <c:when test="${empty e.dueDate}">
                                <span class="muted">&mdash;</span>
                            </c:when>
                            <c:otherwise>
                                ${e.dueDate}
                                <c:if test="${e.overdue}">
                                    <br><span class="badge sev-warn">Overdue</span>
                                </c:if>
                            </c:otherwise>
                        </c:choose>
                    </td>
                    <td class="muted"><c:out value="${e.note}"/></td>
                    <td>
                        <c:choose>
                            <c:when test="${e.pending}">
                                <span class="badge sev-info">Pending</span>
                            </c:when>
                            <c:otherwise>
                                <span class="badge ok">Settled</span>
                            </c:otherwise>
                        </c:choose>
                    </td>
                    <td>
                        <div class="row-actions">
                        <c:if test="${e.pending}">
                            <form method="post" action="${ctx}/ledger/settle" class="inline state-slot"
                                  data-confirm="Mark this entry as settled?">
                                <input type="hidden" name="_csrf"    value="${csrfToken}">
                                <input type="hidden" name="ledgerId" value="${e.ledgerId}">
                                <input type="hidden" name="action"   value="settle">
                                <button type="submit" class="btn ghost" title="Mark as settled">
                                    Settle
                                </button>
                            </form>
                        </c:if>
                        <c:if test="${e.settled}">
                            <form method="post" action="${ctx}/ledger/settle" class="inline state-slot"
                                  data-confirm="Reopen this entry? It will move back to pending.">
                                <input type="hidden" name="_csrf"    value="${csrfToken}">
                                <input type="hidden" name="ledgerId" value="${e.ledgerId}">
                                <input type="hidden" name="action"   value="reopen">
                                <button type="submit" class="btn ghost">
                                    Reopen
                                </button>
                            </form>
                        </c:if>
                        <a class="btn ghost" href="${ctx}/ledger/edit?id=${e.ledgerId}">Edit</a>
                        <form method="post" action="${ctx}/ledger/delete" class="inline"
                              data-confirm="Delete this ledger entry? This cannot be undone.">
                            <input type="hidden" name="_csrf"    value="${csrfToken}">
                            <input type="hidden" name="ledgerId" value="${e.ledgerId}">
                            <button type="submit" class="linklike">delete</button>
                        </form>
                        </div>
                    </td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        </div>
    </c:otherwise>
</c:choose>

<%@ include file="_footer.jspf" %>

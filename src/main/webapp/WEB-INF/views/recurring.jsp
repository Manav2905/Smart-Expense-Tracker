<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c"   uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<c:set var="pageTitle" value="Recurring rules" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>Recurring expenses</h1>
    <p>Each rule auto-creates an expense every time its <em>next due</em>
       date arrives (the scheduler checks hourly). To add a new rule, tick
       <em>Repeat this expense automatically</em> on the
       <a href="${ctx}/expenses/new">Add expense</a> screen.</p>
</section>

<div class="action-bar">
    <a class="btn" href="${ctx}/expenses/new">
        <svg class="icon" viewBox="0 0 24 24"><use href="#i-plus"/></svg> Add new (recurring) expense
    </a>
    <form method="post" action="${ctx}/recurring/run" class="inline">
        <input type="hidden" name="_csrf" value="${csrfToken}">
        <button type="submit" class="btn ghost"
                title="Force the scheduler to process any rules that are due right now">
            Run scheduler now
        </button>
    </form>
</div>

<c:choose>
    <c:when test="${empty rules}">
        <p class="muted">No recurring rules yet. Use
            <a href="${ctx}/expenses/new">Add expense</a> and tick the
            <em>repeat automatically</em> box to create one.</p>
    </c:when>
    <c:otherwise>
        <table>
            <thead>
            <tr>
                <th>Category</th>
                <th class="right">Amount</th>
                <th>Description</th>
                <th>Cadence</th>
                <th>Next due</th>
                <th>Last run</th>
                <th>Active</th>
                <th>Actions</th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="r" items="${rules}">
                <tr>
                    <td><strong><c:out value="${r.categoryName}"/></strong></td>
                    <td class="right">
                        &#8377;&nbsp;<fmt:formatNumber value="${r.amount}" type="number"
                                          minFractionDigits="2" maxFractionDigits="2"/>
                    </td>
                    <td><c:out value="${r.description}"/></td>
                    <td>${r.cadence}</td>
                    <td>${r.nextDue}</td>
                    <td>
                        <c:choose>
                            <c:when test="${empty r.lastRun}"><span class="muted">never</span></c:when>
                            <c:otherwise>${r.lastRun}</c:otherwise>
                        </c:choose>
                    </td>
                    <td>
                        <c:choose>
                            <c:when test="${r.active}"><span class="badge ok">Active</span></c:when>
                            <c:otherwise><span class="muted">paused</span></c:otherwise>
                        </c:choose>
                    </td>
                    <td>
                        <div class="row-actions">
                        <form method="post" action="${ctx}/recurring/delete" class="inline"
                              data-confirm="Delete this recurring rule? Future auto-generated expenses will stop.">
                            <input type="hidden" name="_csrf"       value="${csrfToken}">
                            <input type="hidden" name="recurringId" value="${r.recurringId}">
                            <button type="submit" class="linklike">delete</button>
                        </form>
                        </div>
                    </td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
    </c:otherwise>
</c:choose>

<%@ include file="_footer.jspf" %>

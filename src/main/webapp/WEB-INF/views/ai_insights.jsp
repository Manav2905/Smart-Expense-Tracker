<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c"  uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<c:set var="pageTitle" value="AI insights" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>AI insights &mdash; ${month}/${year}</h1>
    <p>Unusual spending and trend callouts based on your history.
       <span class="muted">Source: <c:out value="${aiName}"/></span></p>
</section>

<form method="get" action="${ctx}/ai/insights" class="filter-bar">
    <label>Month
        <input type="number" name="month" value="${month}" min="1" max="12" style="width:5rem">
    </label>
    <label>Year
        <input type="number" name="year" value="${year}" min="2000" max="2100" style="width:6rem">
    </label>
    <div><button type="submit"
                 style="height:38.32px;min-height:38.32px;padding:0 1.15rem;display:inline-flex;align-items:center;justify-content:center;line-height:normal;">Refresh</button></div>
</form>

<c:choose>
    <c:when test="${empty insights}">
        <p class="muted">No insights to show. Add a few expenses first.</p>
    </c:when>
    <c:otherwise>
        <ul class="insights">
            <c:forEach var="i" items="${insights}">
                <li class="sev-${fn:toLowerCase(i.severity())}">
                    <span class="badge sev-${fn:toLowerCase(i.severity())}">${i.severity()}</span>
                    <c:out value="${i.message()}"/>
                </li>
            </c:forEach>
        </ul>
    </c:otherwise>
</c:choose>

<p>
    <a class="btn ghost" href="${ctx}/ai/budgets/suggest">
        See AI-suggested budgets for next month &rarr;
    </a>
</p>

<%@ include file="_footer.jspf" %>

<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c"   uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<c:set var="pageTitle" value="Budgets" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>Budgets &mdash; ${month}/${year}</h1>
    <p>Set a monthly cap per category (or one overall cap). Pair this with
       the report and the insights to catch overspending early.</p>
</section>

<form method="get" action="${ctx}/budgets" class="filter-bar">
    <label>Month
        <input type="number" name="month" value="${month}" min="1" max="12" style="width:5rem">
    </label>
    <label>Year
        <input type="number" name="year" value="${year}" min="2000" max="2100" style="width:6rem">
    </label>
    <div><button type="submit"
                 style="height:38.32px;min-height:38.32px;padding:0 1.15rem;display:inline-flex;align-items:center;justify-content:center;line-height:normal;">View</button></div>
</form>

<h2>Set or change a budget</h2>
<form method="post" action="${ctx}/budgets" class="stacked">
    <input type="hidden" name="_csrf" value="${csrfToken}">
    <input type="hidden" name="month" value="${month}">
    <input type="hidden" name="year"  value="${year}">

    <label>
        Category
        <select name="categoryId">
            <option value="">Overall (no category)</option>
            <c:forEach var="cat" items="${categories}">
                <option value="${cat.categoryId}"><c:out value="${cat.name}"/></option>
            </c:forEach>
        </select>
    </label>
    <label>
        Monthly limit (&#8377;)
        <input type="number" name="monthlyLimit" step="0.01" min="0.01" required>
    </label>
    <div style="display:flex;gap:0.75rem;flex-wrap:wrap;margin-top:0.9rem;align-items:center;">
        <button type="submit">Save budget</button>
        <a class="btn ghost" href="${ctx}/report?month=${month}&amp;year=${year}">
            See actual vs budget &rarr;
        </a>
    </div>
</form>

<h2>Current budgets</h2>
<c:choose>
    <c:when test="${empty budgets}">
        <p class="muted">No budgets set for this month yet.</p>
    </c:when>
    <c:otherwise>
        <table>
            <thead>
            <tr>
                <th>Category</th>
                <th class="right">Monthly limit</th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="b" items="${budgets}">
                <tr>
                    <td>
                        <c:choose>
                            <c:when test="${b.categoryId == null}"><strong>Overall</strong></c:when>
                            <c:otherwise><c:out value="${b.categoryName}"/></c:otherwise>
                        </c:choose>
                    </td>
                    <td class="right">
                        &#8377;&nbsp;<fmt:formatNumber value="${b.monthlyLimit}" type="number"
                                          minFractionDigits="2" maxFractionDigits="2"/>
                    </td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        <p class="muted" style="font-size:0.85rem;">
            To change a row, re-submit the form above with the same category.
            The previous value is replaced atomically.
        </p>
    </c:otherwise>
</c:choose>

<%@ include file="_footer.jspf" %>

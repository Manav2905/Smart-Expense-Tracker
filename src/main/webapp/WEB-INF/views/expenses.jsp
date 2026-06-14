<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<c:set var="pageTitle" value="My expenses" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>My expenses</h1>
    <p>Search, filter, edit and export your day-to-day spending. Tick
       <em>Repeat automatically</em> on a new expense to turn it into a
       recurring rule.</p>
</section>

<div class="action-bar">
    <a class="btn" href="${ctx}/expenses/new">
        <svg class="icon" viewBox="0 0 24 24"><use href="#i-plus"/></svg> Add expense
    </a>
    <c:set var="qs" value="${pageContext.request.queryString}"/>
    <a class="btn ghost" href="${ctx}/expenses/export.csv<c:if test='${not empty qs}'>?${qs}</c:if>">
        Export CSV
    </a>
    <a class="btn ghost" href="${ctx}/recurring">
        <svg class="icon" viewBox="0 0 24 24"><use href="#i-repeat"/></svg> Recurring rules
    </a>
</div>

<%-- CSV bulk import. CSRF token rides in the *querystring* on purpose:
     CsrfFilter reads it via getParameter() before the multipart body has
     been parsed, so a hidden form field inside the multipart payload
     wouldn't be visible to the filter. --%>
<form method="post"
      action="${ctx}/expenses/import?_csrf=${csrfToken}"
      enctype="multipart/form-data"
      class="filter-bar">
    <label>Import CSV
        <input type="file" name="file" accept=".csv,text/csv" required>
    </label>
        <button type="submit" class="equal-action-btn"
            style="min-width:7rem;min-height:38.33px;height:38.33px;padding:0 1.15rem;font-size:0.98rem;font-weight:600;line-height:normal;display:inline-flex;align-items:center;justify-content:center;">Upload</button>
    <span class="muted">Header: date,category,amount,description</span>
</form>

<%-- Filter bar. method=get so the criteria show up in the querystring
     and the page is shareable / bookmarkable. Each input keeps its
     previously submitted value so the form acts as a "current state"
     display, not a write-only entry box. --%>
<form method="get" action="${ctx}/expenses" class="filter-bar">
    <label>From
        <input type="date" name="from" value="${f_from}">
    </label>
    <label>To
        <input type="date" name="to" value="${f_to}">
    </label>
    <label>Category
        <select name="categoryId">
            <option value="" style="background-color:#f5f5f5 !important;color:#111111 !important;">(any)</option>
            <c:forEach var="cat" items="${categories}">
                <option value="${cat.categoryId}"
                        style="background-color:#f5f5f5 !important;color:#111111 !important;"
                        <c:if test="${f_categoryId eq cat.categoryId.toString()}">selected</c:if>>
                    <c:out value="${cat.name}"/>
                </option>
            </c:forEach>
        </select>
    </label>
    <label>Min amount
        <input type="number" name="minAmount" value="${f_minAmount}"
               step="0.01" min="0" placeholder="amount" style="width:6rem">
    </label>
    <label>Max amount
        <input type="number" name="maxAmount" value="${f_maxAmount}"
               step="0.01" min="0" placeholder="amount" style="width:6rem">
    </label>
    <label>Text
        <input type="text" name="q" value="${f_text}" maxlength="120"
               placeholder="description contains...">
    </label>
    <div class="filter-actions" style="display:inline-flex;flex-direction:row;flex-wrap:nowrap;align-items:center;gap:0.5rem;">
        <button type="submit" class="equal-action-btn"
                style="min-width:7rem;min-height:38.33px;height:38.33px;padding:0 1.15rem;font-size:0.98rem;font-weight:600;line-height:normal;display:inline-flex;align-items:center;justify-content:center;">Filter</button>
        <c:if test="${filterActive}">
            <a class="btn ghost equal-action-btn"
               style="min-width:7rem;min-height:38.33px;height:38.33px;padding:0 1.15rem;font-size:0.98rem;font-weight:600;line-height:normal;display:inline-flex;align-items:center;justify-content:center;white-space:nowrap;"
               href="${pageContext.request.contextPath}/expenses">Clear</a>
        </c:if>
    </div>
</form>

<c:if test="${filterActive and empty expenses}">
    <p class="muted">No expenses match these filters.</p>
</c:if>

<c:choose>
    <c:when test="${empty expenses and not filterActive}">
        <p class="muted">No expenses yet. Add your first one.</p>
    </c:when>
    <c:when test="${not empty expenses}">
        <table>
            <thead>
            <tr>
                <th>Date</th>
                <th>Category</th>
                <th>Description</th>
                <th class="right">Amount</th>
                <th></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="e" items="${expenses}">
                <tr>
                    <td>${e.expenseDate}</td>
                    <td><c:out value="${e.categoryName}"/></td>
                    <td><c:out value="${e.description}"/></td>
                    <td class="right">
                        &#8377;&nbsp;<fmt:formatNumber value="${e.amount}" type="number"
                                          minFractionDigits="2" maxFractionDigits="2"/>
                    </td>
                    <td class="right">
                        <div class="row-actions">
                        <a class="btn ghost" href="${ctx}/expenses/edit?id=${e.expenseId}">Edit</a>
                        <form method="post" action="${ctx}/expenses"
                              class="inline"
                              data-confirm="Delete this expense? This cannot be undone.">
                            <input type="hidden" name="_csrf" value="${csrfToken}">
                            <input type="hidden" name="action" value="delete">
                            <input type="hidden" name="id" value="${e.expenseId}">
                            <button type="submit" class="linklike">delete</button>
                        </form>
                        </div>
                    </td>
                </tr>
            </c:forEach>
            </tbody>
            <tfoot>
            <tr>
                <th colspan="3" class="right">Total</th>
                <th class="right">
                    &#8377;&nbsp;<fmt:formatNumber value="${total}" type="number"
                                      minFractionDigits="2" maxFractionDigits="2"/>
                </th>
                <th></th>
            </tr>
            </tfoot>
        </table>
    </c:when>
</c:choose>

<%@ include file="_footer.jspf" %>

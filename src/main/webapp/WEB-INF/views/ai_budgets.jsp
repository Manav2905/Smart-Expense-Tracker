<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c"   uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<c:set var="pageTitle" value="AI-suggested budgets" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>Suggested budgets for ${month}/${year}</h1>
    <p>Limits proposed from your spending history. Edit any number, untick
       whatever you don't want, and click <em>Apply selected</em>.
       <span class="muted">Source: <c:out value="${aiName}"/></span></p>
</section>

<c:choose>
    <c:when test="${empty recs}">
        <p class="muted">
            Not enough history yet. Add expenses over a few weeks and
            come back &mdash; recommendations need real data to work.
        </p>
    </c:when>
    <c:otherwise>
        <form method="post" action="${pageContext.request.contextPath}/ai/budgets/suggest">
            <input type="hidden" name="_csrf" value="${csrfToken}">
            <input type="hidden" name="month" value="${month}">
            <input type="hidden" name="year"  value="${year}">

            <table>
                <thead>
                <tr>
                    <th>Apply</th>
                    <th>Category</th>
                    <th class="right">Suggested limit</th>
                    <th>Why</th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="r" items="${recs}">
                    <c:set var="key"
                           value="${r.categoryId() == null ? 'overall' : r.categoryId()}"/>
                    <tr>
                        <td>
                            <input type="checkbox" name="apply_${key}" checked>
                        </td>
                        <td><c:out value="${r.categoryName()}"/></td>
                        <td class="right">
                            &#8377;&nbsp;<input type="number" name="limit_${key}"
                                   value="${r.suggestedLimit()}"
                                   step="0.01" min="0.01"
                                   style="width:7rem; text-align:right">
                        </td>
                        <td><c:out value="${r.reason()}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>

            <p>
                <button type="submit">Apply selected</button>
                <a class="btn ghost" href="${ctx}/budgets?month=${month}&amp;year=${year}">
                    View current budgets
                </a>
            </p>
        </form>

        <p class="muted">
            "Applying" creates real budgets for ${month}/${year} via the same
            upsert path as the manual Budgets page &mdash; existing rows for
            the same category are replaced atomically.
        </p>
    </c:otherwise>
</c:choose>

<%@ include file="_footer.jspf" %>

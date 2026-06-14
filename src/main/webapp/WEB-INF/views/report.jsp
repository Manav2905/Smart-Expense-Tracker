<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c"   uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<%@ taglib prefix="fn"  uri="http://java.sun.com/jsp/jstl/functions" %>
<c:set var="pageTitle" value="Monthly report" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>Monthly report &mdash; ${month}/${year}</h1>
    <p>Where your money went this month, and how that compares to your budgets.</p>
</section>

<form method="get" action="${ctx}/report" class="filter-bar">
    <label>Month
        <input type="number" name="month" value="${month}" min="1" max="12" style="width:5rem">
    </label>
    <label>Year
        <input type="number" name="year" value="${year}" min="2000" max="2100" style="width:6rem">
    </label>
    <div><button type="submit"
                 style="height:38.32px;min-height:38.32px;padding:0 1.15rem;display:inline-flex;align-items:center;justify-content:center;line-height:normal;">Refresh</button></div>
</form>

<c:if test="${not empty report}">
    <h2>Total spent</h2>
    <p>
        <strong style="font-size:1.5rem;">
            &#8377;&nbsp;<fmt:formatNumber value="${report.total}" type="number"
                              minFractionDigits="2" maxFractionDigits="2"/>
        </strong>
    </p>

    <h2>By category</h2>
    <c:choose>
        <c:when test="${empty report.byCategory}">
            <p class="muted">No spending recorded for this month.</p>
        </c:when>
        <c:otherwise>
            <%-- ===== Inline SVG bar chart =====
                 Why inline SVG and not a JS library:
                   - zero new dependencies
                   - works with JavaScript disabled
                   - the data is already in the page; we just render shapes
                 Geometry (all values in SVG user units; viewBox scales to fit
                 whatever CSS size we give it):
                   - canvas 600 x 260
                   - bars share `chartW` horizontally, split evenly with a gap
                   - bar height = (value / maxValue) * chartH
            --%>
            <c:set var="chartW" value="560"/>
            <c:set var="chartH" value="180"/>
            <c:set var="padL"   value="20"/>
            <c:set var="padT"   value="20"/>
            <c:set var="n"      value="${fn:length(report.byCategory)}"/>

            <%-- Find the largest value so all bars are scaled relative to it. --%>
            <c:set var="maxVal" value="0"/>
            <c:forEach var="row" items="${report.byCategory}">
                <c:if test="${row.total > maxVal}">
                    <c:set var="maxVal" value="${row.total}"/>
                </c:if>
            </c:forEach>

            <%-- Slot width per bar (column), bar width = 70% of slot. --%>
            <c:set var="slot"  value="${chartW / n}"/>
            <c:set var="barW"  value="${slot * 0.7}"/>
            <c:set var="barGap" value="${(slot - barW) / 2}"/>

            <div class="chart-wrap">
            <svg xmlns="http://www.w3.org/2000/svg"
                 viewBox="0 0 600 260"
                 role="img" aria-label="Spending by category"
                style="width:100%;height:340px;display:block" preserveAspectRatio="none">

                <defs>
                    <linearGradient id="barGrad" x1="0" x2="0" y1="0" y2="1">
                        <stop offset="0%"   stop-color="currentColor"/>
                        <stop offset="100%" stop-color="currentColor" stop-opacity="0.55"/>
                    </linearGradient>
                </defs>

                <%-- Frame and zero-line. --%>
                <line x1="${padL}" y1="${padT + chartH}"
                      x2="${padL + chartW}" y2="${padT + chartH}"
                      stroke="currentColor" stroke-opacity="0.25" stroke-width="1"/>

                <c:forEach var="row" items="${report.byCategory}" varStatus="st">
                    <c:set var="h" value="${maxVal > 0 ? (row.total / maxVal) * chartH : 0}"/>
                    <c:set var="x" value="${padL + (st.index * slot) + barGap}"/>
                    <c:set var="y" value="${padT + chartH - h}"/>

                    <rect x="${x}" y="${y}" width="${barW}" height="${h}"
                          rx="4" ry="4"
                          fill="url(#barGrad)">
                        <title><c:out value="${row.categoryName}"/>:
                            <fmt:formatNumber value="${row.total}" type="number"
                                              minFractionDigits="2" maxFractionDigits="2"/></title>
                    </rect>

                    <%-- Amount above the bar. --%>
                    <text x="${x + (barW / 2)}" y="${y - 6}"
                          font-size="11" font-weight="600" text-anchor="middle" fill="currentColor">
                        <fmt:formatNumber value="${row.total}" type="number"
                                          maxFractionDigits="0"/>
                    </text>

                    <%-- Category label below the axis. --%>
                    <text x="${x + (barW / 2)}" y="${padT + chartH + 16}"
                          font-size="11" text-anchor="middle" fill="currentColor" fill-opacity="0.65">
                        <c:out value="${row.categoryName}"/>
                    </text>
                </c:forEach>
            </svg>
            </div>

            <table>
                <thead>
                <tr><th>Category</th><th class="right">Total</th></tr>
                </thead>
                <tbody>
                <c:forEach var="row" items="${report.byCategory}">
                    <tr>
                        <td><c:out value="${row.categoryName}"/></td>
                        <td class="right">
                            &#8377;&nbsp;<fmt:formatNumber value="${row.total}" type="number"
                                              minFractionDigits="2" maxFractionDigits="2"/>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>

    <h2>Budget vs actual</h2>
    <c:choose>
        <c:when test="${empty report.budgetStatus}">
            <p class="muted">No budgets defined for this month.</p>
        </c:when>
        <c:otherwise>
            <table>
                <thead>
                <tr>
                    <th>Category</th>
                    <th class="right">Limit</th>
                    <th class="right">Spent</th>
                    <th class="right">Remaining</th>
                    <th style="width:30%">Budget used</th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="b" items="${report.budgetStatus}">
                    <%-- Compute percent only when a limit exists. --%>
                    <c:set var="pct" value="0"/>
                    <c:if test="${b.limit != null and b.limit > 0}">
                        <c:set var="pct" value="${(b.spent / b.limit) * 100}"/>
                    </c:if>
                    <c:set var="width" value="${pct > 100 ? 100 : pct}"/>
                    <tr>
                        <td><c:out value="${b.categoryName}"/></td>
                        <td class="right">
                            <c:choose>
                                <c:when test="${b.limit == null}">&mdash;</c:when>
                                <c:otherwise>
                                    &#8377;&nbsp;<fmt:formatNumber value="${b.limit}" type="number"
                                                      minFractionDigits="2" maxFractionDigits="2"/>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <td class="right">
                            &#8377;&nbsp;<fmt:formatNumber value="${b.spent}" type="number"
                                              minFractionDigits="2" maxFractionDigits="2"/>
                        </td>
                        <td class="right">
                            <c:choose>
                                <c:when test="${b.limit == null}">&mdash;</c:when>
                                <c:otherwise>
                                    <span class="${b.overBudget ? 'over' : ''}">
                                        &#8377;&nbsp;<fmt:formatNumber value="${b.remaining}" type="number"
                                                          minFractionDigits="2" maxFractionDigits="2"/>
                                    </span>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <td>
                            <c:if test="${b.limit != null}">
                                <div class="bar">
                                    <div class="bar-fill ${b.overBudget ? 'over' : ''}"
                                         style="width:${width}%"></div>
                                </div>
                                <span class="muted">
                                    <fmt:formatNumber value="${pct}" type="number"
                                                      maxFractionDigits="0"/>%
                                </span>
                            </c:if>
                        </td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>
</c:if>

<p>
    <a class="btn ghost" href="${ctx}/budgets?month=${month}&amp;year=${year}">
        Edit budgets for this month
    </a>
</p>

<%@ include file="_footer.jspf" %>

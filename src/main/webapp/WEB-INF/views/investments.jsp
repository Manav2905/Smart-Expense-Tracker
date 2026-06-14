<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c"   uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<c:set var="pageTitle" value="Investments" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>Investment portfolio</h1>
    <p>Track your stocks, mutual funds, gold and more. Live prices come from
       Yahoo Finance for any holding with a ticker symbol.</p>
</section>

<%-- ============================ summary cards ============================ --%>
<div class="card-grid" style="margin-top:0.25rem;">
    <div class="card" style="cursor:default;">
        <span class="card-icon" style="background:var(--warn-soft); color:var(--warn-text);">
            <svg class="icon" viewBox="0 0 24 24"><use href="#i-coin"/></svg>
        </span>
        <span class="card-title">Total invested</span>
        <span class="card-sub">
            <strong style="font-size:1.25rem;">
                &#8377;&nbsp;<fmt:formatNumber value="${summary.invested}" type="number"
                                  minFractionDigits="2" maxFractionDigits="2"/>
            </strong><br>
            <span class="muted">${summary.holdings} holding<c:if test="${summary.holdings ne 1}">s</c:if></span>
        </span>
    </div>
    <div class="card" style="cursor:default;">
        <span class="card-icon" style="background:var(--success-soft); color:var(--success-text);">
            <svg class="icon" viewBox="0 0 24 24"><use href="#i-chart"/></svg>
        </span>
        <span class="card-title">Current value</span>
        <span class="card-sub">
            <strong style="font-size:1.25rem;">
                &#8377;&nbsp;<fmt:formatNumber value="${summary.currentValue}" type="number"
                                  minFractionDigits="2" maxFractionDigits="2"/>
            </strong><br>
            <span class="muted">at latest market price</span>
        </span>
    </div>
    <div class="card" style="cursor:default;">
        <span class="card-icon"
              style="background:${summary.profit ? 'var(--success-soft)' : 'var(--danger-soft)'};
                     color:${summary.profit ? 'var(--success-text)' : 'var(--danger-text)'};">
            <svg class="icon" viewBox="0 0 24 24"><use href="#i-target"/></svg>
        </span>
        <span class="card-title">${summary.profit ? 'Total profit' : 'Total loss'}</span>
        <span class="card-sub">
            <strong style="font-size:1.25rem;
                           color:${summary.profit ? 'var(--success-text)' : 'var(--danger-text)'};">
                ${summary.profit ? '+' : ''}&#8377;&nbsp;<fmt:formatNumber value="${summary.profitLoss}"
                    type="number" minFractionDigits="2" maxFractionDigits="2"/>
            </strong><br>
            <span class="muted">
                <fmt:formatNumber value="${summary.profitLossPercent}" type="number"
                                  maxFractionDigits="2"/>% overall
            </span>
        </span>
    </div>
</div>

<%-- ================================ actions =============================== --%>
<div class="action-bar">
    <a class="btn" href="${ctx}/investments/new">
        <svg class="icon" viewBox="0 0 24 24"><use href="#i-plus"/></svg> Add new investment
    </a>
</div>

<%-- ================================ table ================================= --%>
<c:choose>
    <c:when test="${empty views}">
        <p class="muted">No investments yet. <a href="${ctx}/investments/new">Add your first
            holding</a> to start tracking your portfolio.</p>
    </c:when>
    <c:otherwise>
        <div class="table-wrap">
        <table class="compact">
            <thead>
            <tr>
                <th>Asset</th>
                <th>Type</th>
                <th class="right">Quantity</th>
                <th class="right">Buy price</th>
                <th class="right">Current price</th>
                <th class="right">Invested</th>
                <th class="right">Current value</th>
                <th class="right">P/L</th>
                <th>Actions</th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="v" items="${views}">
                <tr>
                    <td>
                        <strong><c:out value="${v.investment.assetName}"/></strong>
                        <c:if test="${v.investment.hasTicker}">
                            <br><span class="muted" style="font-size:0.8rem;">
                                ${v.investment.tickerSymbol}
                                <c:if test="${v.live}">
                                    <span class="badge ok" style="font-size:0.65rem; padding:0.05rem 0.4rem;">LIVE</span>
                                </c:if>
                                <c:if test="${v.livePriceMissing}">
                                    <span class="badge sev-warn" style="font-size:0.65rem; padding:0.05rem 0.4rem;"
                                          title="Could not fetch price from Yahoo Finance">offline</span>
                                </c:if>
                            </span>
                        </c:if>
                    </td>
                    <td><c:out value="${v.investment.investmentType}"/></td>
                    <td class="right">
                        <fmt:formatNumber value="${v.investment.quantity}" type="number"
                                          maxFractionDigits="6"/>
                    </td>
                    <td class="right">
                        <span class="cell-stack">
                            <span>&#8377;&nbsp;<fmt:formatNumber value="${v.investment.purchasePrice}" type="number"
                                              minFractionDigits="2" maxFractionDigits="4"/></span>
                            <span class="cell-sub">${v.investment.purchaseDate}</span>
                        </span>
                    </td>
                    <td class="right">
                        &#8377;&nbsp;<fmt:formatNumber value="${v.currentPrice}" type="number"
                                          minFractionDigits="2" maxFractionDigits="4"/>
                    </td>
                    <td class="right">
                        &#8377;&nbsp;<fmt:formatNumber value="${v.investedAmount}" type="number"
                                          minFractionDigits="2" maxFractionDigits="2"/>
                    </td>
                    <td class="right">
                        <strong>
                            &#8377;&nbsp;<fmt:formatNumber value="${v.currentValue}" type="number"
                                              minFractionDigits="2" maxFractionDigits="2"/>
                        </strong>
                    </td>
                    <td class="right">
                        <span class="cell-stack">
                            <strong class="pl-value" style="color:${v.profit ? 'var(--success-text)' : 'var(--danger-text)'};">
                                <c:choose>
                                    <c:when test="${v.profit}"><span class="pl-sign">+</span></c:when>
                                    <c:otherwise><span class="pl-sign">&#8722;</span></c:otherwise>
                                </c:choose>&#8377;&nbsp;<fmt:formatNumber
                                    value="${v.profit ? v.profitLoss : -v.profitLoss}"
                                    type="number" minFractionDigits="2" maxFractionDigits="2"/>
                            </strong>
                            <span class="cell-sub ${v.profit ? 'tone-up' : 'tone-down'}">
                                <fmt:formatNumber value="${v.profitLossPercent}" type="number"
                                                  maxFractionDigits="2"/>%
                            </span>
                        </span>
                    </td>
                    <td>
                        <div class="row-actions">
                        <a class="btn ghost" href="${ctx}/investments/edit?id=${v.investment.investmentId}">Edit</a>
                        <form method="post" action="${ctx}/investments/delete" class="inline"
                              data-confirm="Delete this investment? This cannot be undone.">
                            <input type="hidden" name="_csrf"        value="${csrfToken}">
                            <input type="hidden" name="investmentId" value="${v.investment.investmentId}">
                            <button type="submit" class="linklike">delete</button>
                        </form>
                        </div>
                    </td>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        </div>
        <p class="muted" style="margin-top:0.75rem; font-size:0.85rem;">
            Live prices refresh every 5 minutes (cached server-side). Reload the
            page after that to force a fresh quote.
        </p>
    </c:otherwise>
</c:choose>

<%@ include file="_footer.jspf" %>

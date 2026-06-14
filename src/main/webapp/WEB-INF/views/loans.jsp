<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c"   uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fmt" uri="http://java.sun.com/jsp/jstl/fmt" %>
<c:set var="pageTitle" value="Loans &amp; EMIs" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>Loans &amp; EMIs</h1>
    <p>Keep all your borrowings in one place. We compute the EMI for you and
       remind you what's still outstanding.</p>
</section>

<%-- ============================ summary cards ============================ --%>
<div class="card-grid" style="margin-top:0.25rem;">
    <div class="card" style="cursor:default;">
        <span class="card-icon" style="background:var(--warn-soft); color:var(--warn-text);">
            <svg class="icon" viewBox="0 0 24 24"><use href="#i-bank"/></svg>
        </span>
        <span class="card-title">Active loans</span>
        <span class="card-sub">
            <strong style="font-size:1.25rem;">${summary.activeLoans}</strong>
            <c:if test="${summary.totalLoans gt summary.activeLoans}">
                <span class="muted">&nbsp;of ${summary.totalLoans} total</span>
            </c:if>
        </span>
    </div>
    <div class="card" style="cursor:default;">
        <span class="card-icon" style="background:var(--danger-soft); color:var(--danger-text);">
            <svg class="icon" viewBox="0 0 24 24"><use href="#i-wallet"/></svg>
        </span>
        <span class="card-title">Total outstanding</span>
        <span class="card-sub">
            <strong style="font-size:1.25rem; color:var(--danger-text);">
                &#8377;&nbsp;<fmt:formatNumber value="${summary.totalOutstanding}" type="number"
                                  minFractionDigits="2" maxFractionDigits="2"/>
            </strong><br>
            <span class="muted">remaining EMIs &times; EMI amount</span>
        </span>
    </div>
    <div class="card" style="cursor:default;">
        <span class="card-icon" style="background:var(--info-soft, var(--warn-soft)); color:var(--info-text, var(--warn-text));">
            <svg class="icon" viewBox="0 0 24 24"><use href="#i-target"/></svg>
        </span>
        <span class="card-title">Monthly EMI burden</span>
        <span class="card-sub">
            <strong style="font-size:1.25rem;">
                &#8377;&nbsp;<fmt:formatNumber value="${summary.monthlyEmiBurden}" type="number"
                                  minFractionDigits="2" maxFractionDigits="2"/>
            </strong><br>
            <span class="muted">total EMIs you owe every month</span>
        </span>
    </div>
</div>

<%-- ================================ actions =============================== --%>
<div class="action-bar">
    <a class="btn" href="${ctx}/loans/new">
        <svg class="icon" viewBox="0 0 24 24"><use href="#i-plus"/></svg> Add new loan
    </a>
</div>

<%-- ================================ table ================================= --%>
<c:choose>
    <c:when test="${empty loans}">
        <p class="muted">No loans yet. <a href="${ctx}/loans/new">Add your first loan</a>
            to start tracking EMIs.</p>
    </c:when>
    <c:otherwise>
        <div class="table-wrap">
        <table class="compact">
            <thead>
            <tr>
                <th>Loan</th>
                <th>Bank / lender</th>
                <th class="right">Principal</th>
                <th class="right">Rate</th>
                <th class="right">EMI</th>
                <th>Progress</th>
                <th class="right">Outstanding</th>
                <th>This month</th>
                <th>Actions</th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="l" items="${loans}">
                <tr>
                    <td>
                        <strong><c:out value="${l.loanType}"/></strong>
                        <c:if test="${not empty l.note}">
                            <br><span class="muted" style="font-size:0.8rem;"><c:out value="${l.note}"/></span>
                        </c:if>
                    </td>
                    <td style="white-space:nowrap;"><c:out value="${l.bankName}"/></td>
                    <td class="right" style="white-space:nowrap;">
                        &#8377;&nbsp;<fmt:formatNumber value="${l.principalAmount}" type="number"
                                          minFractionDigits="2" maxFractionDigits="2"/>
                        <br><span class="muted" style="font-size:0.8rem; white-space:nowrap;">started ${l.startDate}</span>
                    </td>
                    <td class="right" style="white-space:nowrap;">
                        <fmt:formatNumber value="${l.interestRate}" type="number"
                                          minFractionDigits="2" maxFractionDigits="3"/>%
                        <br><span class="muted" style="font-size:0.8rem;">p.a.</span>
                    </td>
                    <td class="right" style="white-space:nowrap;">
                        <strong>&#8377;&nbsp;<fmt:formatNumber value="${l.emiAmount}" type="number"
                                                  minFractionDigits="2" maxFractionDigits="2"/></strong>
                        <br><span class="muted" style="font-size:0.8rem;">&times; ${l.tenureMonths} months</span>
                    </td>
                    <td style="white-space:nowrap;">
                        ${l.emisPaid} / ${l.tenureMonths}
                        <br><span class="muted" style="font-size:0.8rem;">
                            <fmt:formatNumber value="${l.progressPercent}" type="number"
                                              maxFractionDigits="1"/>% paid
                        </span>
                    </td>
                    <td class="right" style="white-space:nowrap;">
                        <strong style="color:var(--danger-text);">
                            &#8377;&nbsp;<fmt:formatNumber value="${l.outstandingAmount}" type="number"
                                              minFractionDigits="2" maxFractionDigits="2"/>
                        </strong>
                    </td>
                    <td style="white-space:nowrap;">
                        <c:choose>
                            <c:when test="${not l.active}">
                                <span class="badge ok">Closed</span>
                            </c:when>
                            <c:when test="${l.paidThisMonth}">
                                <span class="badge ok">Paid</span>
                                <br><span class="muted" style="font-size:0.78rem;">${l.lastPaidMonth}</span>
                            </c:when>
                            <c:otherwise>
                                <span class="badge sev-warn">Pending</span>
                            </c:otherwise>
                        </c:choose>
                    </td>
                    <td>
                        <div class="row-actions">
                            <c:if test="${l.active and not l.paidThisMonth}">
                                <form method="post" action="${ctx}/loans/pay" class="inline"
                                      data-confirm="Record this month’s EMI as paid?">
                                    <input type="hidden" name="_csrf"  value="${csrfToken}">
                                    <input type="hidden" name="loanId" value="${l.loanId}">
                                    <button type="submit" class="btn ghost"
                                            title="Record this month's EMI as paid">
                                        Pay EMI
                                    </button>
                                </form>
                            </c:if>
                            <a class="btn ghost" href="${ctx}/loans/edit?id=${l.loanId}">Edit</a>
                            <form method="post" action="${ctx}/loans/delete" class="inline"
                                  data-confirm="Delete this loan? Payment history will be lost.">
                                <input type="hidden" name="_csrf"  value="${csrfToken}">
                                <input type="hidden" name="loanId" value="${l.loanId}">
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

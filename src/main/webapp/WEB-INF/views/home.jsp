<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="Dashboard" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>Welcome back, ${sessionScope['session.user'].username}</h1>
    <p>Track your spending, stay on top of budgets, and let the insights engine surface the unusual stuff.</p>
</section>

<h2>Quick actions</h2>
<div class="card-grid">
    <a class="card" href="${pageContext.request.contextPath}/expenses/new">
        <span class="card-icon"><svg class="icon" viewBox="0 0 24 24"><use href="#i-plus"/></svg></span>
        <span class="card-title">Add an expense</span>
        <span class="card-sub">Log a new transaction in seconds</span>
    </a>
    <a class="card" href="${pageContext.request.contextPath}/expenses">
        <span class="card-icon"><svg class="icon" viewBox="0 0 24 24"><use href="#i-list"/></svg></span>
        <span class="card-title">My expenses</span>
        <span class="card-sub">Search, filter, edit, export</span>
    </a>
    <a class="card" href="${pageContext.request.contextPath}/budgets">
        <span class="card-icon"><svg class="icon" viewBox="0 0 24 24"><use href="#i-wallet"/></svg></span>
        <span class="card-title">Budgets</span>
        <span class="card-sub">Set monthly category limits</span>
    </a>
    <a class="card" href="${pageContext.request.contextPath}/ledger">
        <span class="card-icon"><svg class="icon" viewBox="0 0 24 24"><use href="#i-users"/></svg></span>
        <span class="card-title">People ledger</span>
        <span class="card-sub">Money lent to or borrowed from friends and family</span>
    </a>
    <a class="card" href="${pageContext.request.contextPath}/loans">
        <span class="card-icon"><svg class="icon" viewBox="0 0 24 24"><use href="#i-bank"/></svg></span>
        <span class="card-title">Loans &amp; EMIs</span>
        <span class="card-sub">Bank loans with auto-computed EMI and outstanding balance</span>
    </a>
    <a class="card" href="${pageContext.request.contextPath}/investments">
        <span class="card-icon"><svg class="icon" viewBox="0 0 24 24"><use href="#i-coin"/></svg></span>
        <span class="card-title">Investments</span>
        <span class="card-sub">Stocks, funds &amp; gold with live prices and P/L</span>
    </a>
    <a class="card" href="${pageContext.request.contextPath}/report">
        <span class="card-icon"><svg class="icon" viewBox="0 0 24 24"><use href="#i-chart"/></svg></span>
        <span class="card-title">Monthly report</span>
        <span class="card-sub">Pie chart, bars, totals at a glance</span>
    </a>
    <a class="card" href="${pageContext.request.contextPath}/chat">
        <span class="card-icon"><svg class="icon" viewBox="0 0 24 24"><use href="#i-sparkles"/></svg></span>
        <span class="card-title">Assistant</span>
        <span class="card-sub">Ask questions about your money in plain English</span>
    </a>
    <c:if test="${sessionScope['session.user'].admin}">
        <a class="card" href="${pageContext.request.contextPath}/admin">
            <span class="card-icon"><svg class="icon" viewBox="0 0 24 24"><use href="#i-shield"/></svg></span>
            <span class="card-title">Admin console</span>
            <span class="card-sub">User roles and audit log</span>
        </a>
    </c:if>
</div>

<%@ include file="_footer.jspf" %>

<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="Forgot password" scope="request"/>
<c:set var="mainNarrow" value="true" scope="request"/>
<%@ include file="_header.jspf" %>

<h1>Forgot password</h1>

<c:if test="${not empty info}">
    <p class="msg-ok">${info}</p>
</c:if>

<p class="muted">
    If the email exists in the system, the reset instructions are sent to that
    inbox only.
</p>

<form method="post" action="${pageContext.request.contextPath}/forgot" class="stacked">
    <label>
        Account email
        <input type="email" name="email" required autofocus>
    </label>
    <button type="submit">Send reset link</button>
</form>

<p class="muted">
    <a href="${pageContext.request.contextPath}/login">&laquo; Back to log in</a>
</p>

<%@ include file="_footer.jspf" %>

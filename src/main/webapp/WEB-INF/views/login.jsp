<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="Log in" scope="request"/>
<c:set var="mainNarrow" value="true" scope="request"/>
<%@ include file="_header.jspf" %>

<h1>Log in</h1>

<p>
    <a class="btn-ghost" href="${pageContext.request.contextPath}/oauth/google/start">Continue with Google</a>
</p>

<form method="post" action="${pageContext.request.contextPath}/login" class="stacked">
    <input type="hidden" name="_csrf" value="${csrfToken}">
    <label>
        Username
        <input type="text" name="username" value="${username}" autofocus required>
    </label>
    <label>
        Password
        <input type="password" name="password" required>
    </label>
    <button type="submit">Log in</button>
</form>

<p class="muted">
    No account yet?
    <a href="${pageContext.request.contextPath}/register">Create one</a>.
    &nbsp;|&nbsp;
    <a href="${pageContext.request.contextPath}/forgot">Forgot password?</a>
</p>

<%@ include file="_footer.jspf" %>

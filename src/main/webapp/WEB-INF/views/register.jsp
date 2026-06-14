<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="Register" scope="request"/>
<c:set var="mainNarrow" value="true" scope="request"/>
<%@ include file="_header.jspf" %>

<h1>Create an account</h1>

<form method="post" action="${pageContext.request.contextPath}/register" class="stacked">
    <input type="hidden" name="_csrf" value="${csrfToken}">
    <label>
        Username
        <input type="text" name="username" value="${username}" autofocus required
               minlength="3" maxlength="32">
    </label>
    <label>
        Password
        <input type="password" name="password" required minlength="6">
    </label>
    <button type="submit" style="margin-top:0.65rem;">Continue with Google</button>
</form>

<p class="muted" style="margin-top:1.25rem;">
    We use Google to verify your email address. After you sign in with Google,
    your account will be created with the chosen username and password, and
    the verified Google email will be linked to it.
</p>

<p class="muted">
    Already have an account?
    <a href="${pageContext.request.contextPath}/login">Log in</a>.
</p>

<%@ include file="_footer.jspf" %>

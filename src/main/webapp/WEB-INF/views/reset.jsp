<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="Choose a new password" scope="request"/>
<c:set var="mainNarrow" value="true" scope="request"/>
<%@ include file="_header.jspf" %>

<h1>Choose a new password</h1>

<form method="post" action="${pageContext.request.contextPath}/reset" class="stacked">
    <input type="hidden" name="_csrf" value="${csrfToken}">
    <input type="hidden" name="token" value="${token}">
    <label>
        New password
        <input type="password" name="password" required autofocus minlength="8">
    </label>
    <button type="submit">Update password</button>
</form>

<%@ include file="_footer.jspf" %>

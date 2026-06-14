<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="Invalid reset link" scope="request"/>
<c:set var="mainNarrow" value="true" scope="request"/>
<%@ include file="_header.jspf" %>

<h1>This reset link is invalid or has expired</h1>

<p>Reset links are valid for 30 minutes and may only be used once.</p>

<p>
    <a href="${pageContext.request.contextPath}/forgot">Request a new link</a>
    &nbsp;|&nbsp;
    <a href="${pageContext.request.contextPath}/login">Back to log in</a>
</p>

<%@ include file="_footer.jspf" %>

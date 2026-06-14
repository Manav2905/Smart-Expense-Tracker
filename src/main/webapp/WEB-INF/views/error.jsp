<%@ page contentType="text/html;charset=UTF-8" language="java" isErrorPage="true" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="Something went wrong" scope="request"/>
<%@ include file="_header.jspf" %>

<%--
    Friendly error page. The container forwards here via <error-page> in
    web.xml whenever an uncaught exception or an HTTP error code happens.
    We never echo the stack trace into the page — that would leak internals
    to anyone who can trigger an error. The full trace goes to the server
    log (the developer's terminal) instead.
--%>

<h1>Something went wrong</h1>

<c:choose>
    <c:when test="${not empty pageContext.errorData and pageContext.errorData.statusCode == 404}">
        <p>The page you asked for doesn&rsquo;t exist.</p>
        <p>
            <code>
                <c:out value="${pageContext.errorData.requestURI}"/>
            </code>
        </p>
    </c:when>
    <c:when test="${not empty pageContext.errorData and pageContext.errorData.statusCode == 403}">
        <p>You don&rsquo;t have permission to do that, or your form was missing a security token.</p>
        <p>Try going back and reloading the page so a fresh token is issued.</p>
    </c:when>
    <c:otherwise>
        <p>The server hit an unexpected problem while handling your request.</p>
        <p class="muted">Status code:
            <c:out value="${pageContext.errorData.statusCode}"/>
        </p>
    </c:otherwise>
</c:choose>

<p>
    <a href="${pageContext.request.contextPath}/home">Back to home</a>
</p>

<%@ include file="_footer.jspf" %>

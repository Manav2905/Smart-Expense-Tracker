<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c"  uri="http://java.sun.com/jsp/jstl/core" %>
<%@ taglib prefix="fn" uri="http://java.sun.com/jsp/jstl/functions" %>
<c:set var="pageTitle" value="Admin console" scope="request"/>
<%@ include file="_header.jspf" %>

<section class="hero">
    <h1>Admin console</h1>
    <p>Manage user roles and review recent security events.</p>
</section>

<h2>Users</h2>
<table class="data">
    <thead>
        <tr>
            <th>ID</th>
            <th>Username</th>
            <th>Email</th>
            <th>Registered</th>
            <th>Admin</th>
            <th>Action</th>
        </tr>
    </thead>
    <tbody>
        <c:forEach var="u" items="${users}">
            <tr>
                <td>${u.userId}</td>
                <td>${u.username}</td>
                <td>${u.email}</td>
                <td>
                    <c:if test="${not empty u.createdAt}">
                        <%-- LocalDateTime.toString() => 2024-01-15T10:30:45[.nnn]; --%>
                        <%-- show only the YYYY-MM-DD HH:MM portion. --%>
                        ${fn:replace(fn:substring(u.createdAt, 0, 16), 'T', ' ')}
                    </c:if>
                </td>
                <td>${u.admin ? 'yes' : 'no'}</td>
                <td>
                    <c:choose>
                        <c:when test="${u.userId == sessionScope['session.user'].userId}">
                            <span class="muted">(you)</span>
                        </c:when>
                        <c:otherwise>
                            <form method="post" action="${pageContext.request.contextPath}/admin/toggle" class="inline">
                                <input type="hidden" name="_csrf" value="${csrfToken}">
                                <input type="hidden" name="userId" value="${u.userId}">
                                <input type="hidden" name="admin" value="${u.admin ? '0' : '1'}">
                                <button type="submit" class="linklike">
                                    ${u.admin ? 'Demote' : 'Promote to admin'}
                                </button>
                            </form>
                        </c:otherwise>
                    </c:choose>
                </td>
            </tr>
        </c:forEach>
    </tbody>
</table>

<h2>Recent audit log</h2>
<c:choose>
    <c:when test="${empty auditLog}">
        <p class="muted">No events recorded yet.</p>
    </c:when>
    <c:otherwise>
        <table class="data">
            <thead>
                <tr>
                    <th>When</th>
                    <th>User</th>
                    <th>Action</th>
                    <th>Detail</th>
                </tr>
            </thead>
            <tbody>
                <c:forEach var="ev" items="${auditLog}">
                    <tr>
                        <td>
                            <c:if test="${not empty ev.occurredAt}">
                                ${fn:replace(fn:substring(ev.occurredAt, 0, 19), 'T', ' ')}
                            </c:if>
                        </td>
                        <td>${empty ev.userId ? '-' : ev.userId}</td>
                        <td>${ev.action}</td>
                        <td>${ev.detail}</td>
                    </tr>
                </c:forEach>
            </tbody>
        </table>
    </c:otherwise>
</c:choose>

<p><a href="${pageContext.request.contextPath}/home">&laquo; Back to home</a></p>

<%@ include file="_footer.jspf" %>

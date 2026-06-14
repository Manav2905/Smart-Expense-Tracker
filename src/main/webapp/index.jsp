<%-- Root entry point: bounce visitors to login (AuthFilter takes over from there). --%>
<% response.sendRedirect(request.getContextPath() + "/login"); %>

<%@ page contentType="text/html;charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>StudyPal Admin User Management</title>
<%@ include file="../fragments/workspace-head.jspf" %>
</head>
<body>
<div class="workspace-shell">
  <%@ include file="../fragments/admin-sidebar.jspf" %>
  <div class="workspace-main">
    <header class="workspace-header"><div class="header-inner"><div><h1>User Management</h1></div><div class="header-badges"><span class="pill">Active Admin</span></div></div></header>
    <main class="workspace-content"><div class="content-inner">
      <section class="hero-card fade-in"><p class="eyebrow">ACCOUNT CONTROL</p><h2>Manage registered StudyPal users.</h2></section>
      <section class="stats-grid fade-in-d1">
        <div class="warm-card stat-card"><p class="stat-label">Total Users</p><p class="stat-value">${stats.totalAccountCount()}</p><p class="stat-hint">All registered accounts</p></div>
        <div class="warm-card stat-card"><p class="stat-label">Students</p><p class="stat-value accent">${stats.studentCount()}</p><p class="stat-hint">Registered students</p></div>
        <div class="warm-card stat-card"><p class="stat-label">Lecturers</p><p class="stat-value">${stats.lecturerCount()}</p><p class="stat-hint">Teaching staff</p></div>
        <div class="warm-card stat-card"><p class="stat-label">Admins</p><p class="stat-value accent">${stats.administratorCount()}</p><p class="stat-hint">System administrators</p></div>
      </section>
      <c:if test="${empty newRole and empty managed}">
        <%@ include file="../fragments/feedback.jspf" %>
      </c:if>
      <section class="management-grid">
        <div class="warm-card fade-in-d2">
          <div class="row-between" style="align-items:center;margin-bottom:16px">
            <h2 style="margin:0">Registered Users</h2>
            <c:choose>
              <c:when test="${empty newRole}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/admin/users/new#create-account">Create Account</a></c:when>
              <c:otherwise><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/admin/users">Cancel</a></c:otherwise>
            </c:choose>
          </div>
          <form class="filter-bar" method="get" action="${pageContext.request.contextPath}/admin/users">
            <div><label for="keyword">Search</label><input id="keyword" name="keyword" maxlength="254"
                 value="<c:out value='${keyword}'/>" placeholder="Name, username, or email"></div>
            <div><label for="roleFilter">Role</label><select id="roleFilter" name="roleFilter">
              <option value="">All Roles</option>
              <c:forEach items="${roles}" var="role"><option value="${role}" ${roleFilter eq role.name() ? 'selected' : ''}>${role}</option></c:forEach>
            </select></div>
            <div><label for="statusFilter">Status</label><select id="statusFilter" name="statusFilter">
              <option value="">All Statuses</option>
              <c:forEach items="${statuses}" var="status"><option value="${status}" ${statusFilter eq status.name() ? 'selected' : ''}>${status}</option></c:forEach>
            </select></div>
            <button class="action-btn action-btn-primary" type="submit">Apply</button>
          </form>
          <div class="table-like">
            <c:forEach items="${entries}" var="entry">
              <div class="soft-card user-row">
                <div class="user-meta"><p class="strong-title"><c:out value="${entry.fullName()}"/></p><span class="muted"><c:out value="${entry.username()}"/></span></div>
                <span class="badge ${entry.role().name() eq 'LECTURER' ? 'accent' : (entry.role().name() eq 'ADMIN' ? 'muted' : '')}">${entry.role()}</span>
                <span class="muted" style="overflow-wrap:anywhere"><c:out value="${entry.email()}"/></span>
                <span class="badge ${entry.status().name() eq 'DISABLED' ? 'accent' : ''}">${entry.status()}</span>
                <span class="muted"><c:out value="${entry.phone()}" default="No phone"/></span>
                <span class="muted">ID: ${entry.id().value()}</span>
                <div class="button-row">
                  <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/admin/users/edit?userId=${entry.id().value()}#edit-account">Manage account</a>
                </div>
              </div>
            </c:forEach>
            <c:if test="${empty entries}"><div class="soft-card"><p class="muted" style="text-align:center;padding:20px;">No users found.</p></div></c:if>
          </div>
          <c:if test="${not empty nextAfter or not empty after}">
            <div class="button-row" style="margin-top:16px">
              <c:url var="firstPage" value="/admin/users">
                <c:param name="keyword" value="${keyword}"/><c:param name="roleFilter" value="${roleFilter}"/><c:param name="statusFilter" value="${statusFilter}"/>
              </c:url>
              <c:if test="${not empty after}"><a class="action-btn action-btn-secondary" href="<c:out value='${firstPage}'/>">First page</a></c:if>
              <c:if test="${not empty nextAfter}">
                <c:url var="nextPage" value="/admin/users">
                  <c:param name="keyword" value="${keyword}"/><c:param name="roleFilter" value="${roleFilter}"/><c:param name="statusFilter" value="${statusFilter}"/><c:param name="after" value="${nextAfter}"/>
                </c:url>
                <a class="action-btn action-btn-secondary" href="<c:out value='${nextPage}'/>">Next page</a>
              </c:if>
            </div>
          </c:if>
        </div>
        <c:if test="${not empty newRole}">
          <%@ include file="create-account.jspf" %>
        </c:if>
        <c:if test="${not empty managed}">
          <%@ include file="edit-account.jspf" %>
        </c:if>
      </section>
    </div></main>
  </div>
</div>
<script src="${pageContext.request.contextPath}/assets/js/app.js"></script>
</body>
</html>

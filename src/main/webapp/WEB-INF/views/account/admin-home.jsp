<%@ page contentType="text/html;charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>StudyPal Admin Home</title>
<%@ include file="../fragments/workspace-head.jspf" %>
</head>
<body>
<div class="workspace-shell">
  <%@ include file="../fragments/admin-sidebar.jspf" %>
  <div class="workspace-main">
    <header class="workspace-header"><div class="header-inner"><div><h1>Admin Home</h1></div><div class="header-badges"><span class="pill">Active Admin</span></div></div></header>
    <main class="workspace-content"><div class="content-inner">
      <section class="hero-card fade-in"><p class="eyebrow">ADMIN CONSOLE</p><h2>Manage users, courses, and learning activity.</h2></section>
      <section class="stats-grid fade-in-d1">
        <div class="warm-card stat-card"><p class="stat-label">Accounts</p><p class="stat-value">${stats.totalAccountCount()}</p><p class="stat-hint">${stats.studentCount()} students / ${stats.lecturerCount()} lecturers / ${stats.administratorCount()} admins</p></div>
        <div class="warm-card stat-card"><p class="stat-label">Courses</p><p class="stat-value accent">${stats.courseCount()}</p><p class="stat-hint">Active and archived courses</p></div>
        <div class="warm-card stat-card"><p class="stat-label">Published Assignments</p><p class="stat-value">${stats.publishedAssignmentCount()}</p><p class="stat-hint">Across all courses</p></div>
        <div class="warm-card stat-card"><p class="stat-label">Enrollment Records</p><p class="stat-value accent">${stats.enrollmentCount()}</p><p class="stat-hint">One record per student and course</p></div>
      </section>
      <section class="panel-grid">
        <div class="warm-card fade-in-d2">
          <h2>System Metrics</h2>
          <div class="table-like">
            <div class="soft-card admin-row"><p class="strong-title">Account Status</p><span class="badge">${stats.activeAccountCount()} active</span><span class="badge accent">${stats.disabledAccountCount()} disabled</span></div>
            <div class="soft-card admin-row"><p class="strong-title">Course Status</p><span class="badge">${stats.activeCourseCount()} active</span><span class="badge accent">${stats.archivedCourseCount()} archived</span></div>
            <div class="soft-card admin-row"><p class="strong-title">Active Enrollment Records</p><span class="badge">${stats.activeEnrollmentCount()}</span><p class="muted">Across all courses, including archived courses.</p></div>
          </div>
        </div>
        <aside class="warm-card fade-in-d3">
          <h2>Administration</h2>
          <div class="table-like">
            <a class="soft-card" href="${pageContext.request.contextPath}/admin/users"><p class="strong-title">User Management</p><p class="muted">Create, edit, disable, and re-enable accounts.</p></a>
            <a class="soft-card" href="${pageContext.request.contextPath}/admin/majors"><p class="strong-title">Major Management</p><p class="muted">Maintain the student major directory.</p></a>
            <a class="soft-card" href="${pageContext.request.contextPath}/courses"><p class="strong-title">Course Management</p><p class="muted">Review course records and lecturer assignments.</p></a>
          </div>
        </aside>
      </section>
    </div></main>
  </div>
</div>
</body>
</html>

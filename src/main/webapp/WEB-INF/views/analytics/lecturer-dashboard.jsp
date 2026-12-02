<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>StudyPal Lecturer Home</title>
<%@ include file="../fragments/workspace-head.jspf" %>
</head>
<body>
<div class="workspace-shell">
  <%@ include file="../fragments/lecturer-sidebar.jspf" %>
  <div class="workspace-main">
    <header class="workspace-header"><div class="header-inner">
      <div><h1>Lecturer Home</h1></div><div class="header-badges"><span class="pill">Active Lecturer</span></div>
    </div></header>
    <main class="workspace-content"><div class="content-inner">
      <section class="hero-card fade-in"><p class="eyebrow">LECTURER WORKSPACE</p><h2>Teaching progress stays visible.</h2></section>
      <section class="stats-grid stats-grid-3 fade-in-d1">
        <div class="warm-card stat-card"><p class="stat-label">Courses</p><p class="stat-value">${fn:length(courses)}</p><p class="stat-hint">Currently teaching</p></div>
        <div class="warm-card stat-card"><p class="stat-label">Published Assignments</p><p class="stat-value accent">${fn:length(assignments)}</p><p class="stat-hint">Across active courses</p></div>
        <div class="warm-card stat-card"><p class="stat-label">Enrollments</p><p class="stat-value accent">${enrollments}</p><p class="stat-hint">Active enrollment records</p></div>
      </section>
      <section class="panel-grid">
        <div class="panel-stack">
          <div class="warm-card fade-in-d2">
            <div class="row-between" style="align-items:center;margin-bottom:16px;flex-wrap:wrap">
              <h2 style="margin:0">Active Assignments</h2>
              <a class="action-btn action-btn-primary" href="${pageContext.request.contextPath}/assignments">Manage Publication</a>
            </div>
            <div class="table-like">
              <c:forEach var="item" items="${assignments}">
                <div class="soft-card" style="overflow-wrap:anywhere">
                  <div class="row-between">
                    <div>
                      <a class="strong-title" href="${pageContext.request.contextPath}/assignments/detail?assignmentId=${item.id()}"><c:out value="${item.title()}"/></a>
                      <p class="muted"><c:out value="${item.courseName()}"/> &middot; <c:out value="${item.courseCode()}"/> &middot; Due <c:out value="${item.deadline()}"/> SGT</p>
                    </div>
                    <span class="badge accent">${item.percent()}%</span>
                  </div>
                  <div class="progress-track" style="margin-top:12px" role="progressbar" aria-label="Assignment completion" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${item.percent()}"><div class="progress-fill" style="--target-width:${item.percent()}%"></div></div>
                  <a class="action-btn action-btn-secondary" style="margin-top:12px" href="${pageContext.request.contextPath}/assignments/progress?assignmentId=${item.id()}">Progress &amp; Feedback</a>
                </div>
              </c:forEach>
              <c:if test="${empty assignments}"><div class="soft-card"><p class="muted" style="text-align:center;padding:20px">No assignments published in active courses.</p></div></c:if>
            </div>
          </div>
          <div class="warm-card fade-in-d2">
            <div class="row-between"><h2>My Courses</h2></div>
            <div class="table-like">
              <c:forEach var="course" items="${courses}">
                <a class="soft-card course-row" style="overflow-wrap:anywhere" href="${pageContext.request.contextPath}/courses/detail?courseId=${course.courseId().value()}">
                  <div><p class="strong-title"><c:out value="${course.courseName()}"/></p>
                    <p class="muted"><c:out value="${course.courseCode().value()}"/> &middot; ${course.semester().academicYear().startYear()} ${course.semester().term()}</p></div>
                  <span class="badge">${course.activeEnrollmentCount()} enrollments</span>
                </a>
              </c:forEach>
              <c:if test="${empty courses}"><div class="soft-card"><p class="muted">No active courses are assigned to you.</p></div></c:if>
            </div>
          </div>
        </div>
        <aside class="warm-card fade-in-d3">
          <h2>Teaching Actions</h2>
          <div class="table-like">
            <a class="soft-card" href="${pageContext.request.contextPath}/courses"><p class="strong-title">Review Courses</p><p class="muted">Open current courses and archived records.</p></a>
            <a class="soft-card" href="${pageContext.request.contextPath}/assignments"><p class="strong-title">Create Assignment</p><p class="muted">Choose an active course to create a draft.</p></a>
          </div>
        </aside>
      </section>
    </div></main>
  </div>
</div>
</body>
</html>

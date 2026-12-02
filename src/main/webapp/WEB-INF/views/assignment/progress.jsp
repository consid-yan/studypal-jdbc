<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<section class="hero-card fade-in" style="overflow-wrap:anywhere">
  <p class="eyebrow"><c:out value="${courseName}"/></p>
  <h2><c:out value="${title}"/></h2>
  <p>Deadline <c:out value="${deadline}"/> (Asia/Singapore)</p>
</section>
<c:if test="${not empty stats}">
  <section class="stats-grid fade-in-d1">
    <div class="warm-card stat-card"><p class="stat-label">Students</p><p class="stat-value">${stats.students()}</p><p class="stat-hint">Active enrollments</p></div>
    <div class="warm-card stat-card"><p class="stat-label">Completion Rate</p><p class="stat-value accent">${stats.percent()}%</p>
      <div class="progress-track" aria-hidden="true"><div class="progress-fill" style="--target-width:${stats.percent()}%"></div></div></div>
    <div class="warm-card stat-card"><p class="stat-label">Completed</p><p class="stat-value">${stats.completed()}</p><p class="stat-hint">Formal progress</p></div>
    <div class="warm-card stat-card"><p class="stat-label">Blocked</p><p class="stat-value accent">${stats.blocked()}</p></div>
  </section>
</c:if>
<section class="management-grid" style="margin-top:24px">
  <div class="warm-card fade-in-d2">
    <c:if test="${not empty stats}">
      <h2>Student Progress</h2>
      <div class="table-like">
        <c:forEach var="row" items="${students}"><%@ include file="progress-row.jspf" %></c:forEach>
        <c:if test="${empty students}"><div class="soft-card"><p class="muted">No active students are enrolled.</p></div></c:if>
      </div>
    </c:if>
    <c:if test="${empty stats or not empty history}">
      <h2 style="margin-top:${empty stats ? 0 : 24}px">Progress History</h2>
      <div class="table-like">
        <c:forEach var="row" items="${history}"><%@ include file="progress-row.jspf" %></c:forEach>
        <c:if test="${empty history}"><div class="soft-card"><p class="muted">No historical progress records are available.</p></div></c:if>
      </div>
    </c:if>
  </div>
  <aside class="warm-card fade-in-d3">
    <h2>Assignment</h2>
    <div class="form-stack">
      <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/assignments/detail?assignmentId=${assignmentId}">Back to Assignment</a>
      <c:if test="${empty stats}"><div class="soft-card"><span class="badge accent">Cancelled</span>
        <p class="muted">Progress history is read-only. Cancelled assignments are excluded from current statistics.</p></div></c:if>
    </div>
  </aside>
</section>
<%@ include file="../learning/end.jspf" %>

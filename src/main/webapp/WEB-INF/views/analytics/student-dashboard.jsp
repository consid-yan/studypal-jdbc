<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<%@ include file="totals.jspf" %>
<div class="student-content learning-grid grid grid-cols-3 gap-6">
  <div class="student-primary col-span-2 space-y-6">
    <section class="warm-card p-6 fade-in-d1">
      <h2 class="text-base font-bold text-textDark mb-4">Today's Focus</h2>
      <div class="space-y-3">
        <c:forEach var="item" items="${focus}">
          <div class="flex items-center justify-between gap-3 p-3 rounded-lg bg-cream/60 border border-border/60 flex-wrap" style="overflow-wrap:anywhere">
            <div><a class="text-sm font-semibold text-textDark" href="${pageContext.request.contextPath}/learning/detail?assignmentId=${item.assignmentId()}"><c:out value="${item.title()}"/></a><p class="text-xs text-textMuted mt-0.5"><c:out value="${item.course()}"/></p></div>
            <div class="flex items-center gap-2 flex-wrap"><span class="text-xs text-textMuted"><c:out value="${item.due()}"/></span><c:set var="progressState" value="${item.status().name()}"/><%@ include file="../learning/status.jspf" %><c:if test="${not empty item.timing()}"><span class="badge accent"><c:out value="${item.timing()}"/></span></c:if></div>
          </div>
        </c:forEach>
        <c:if test="${empty focus}"><p class="text-xs text-textMuted text-center py-4">No pending tasks.</p></c:if>
      </div>
      <div class="flex gap-3 mt-5 flex-wrap">
        <a href="${pageContext.request.contextPath}/learning" class="action-btn action-btn-primary">View My Assignments</a>
        <a href="${pageContext.request.contextPath}/student/progress" class="action-btn action-btn-secondary">Study Statistics</a>
      </div>
    </section>
    <%@ include file="course-progress.jspf" %>
    <%@ include file="status-chart.jspf" %>
  </div>
  <div class="student-aside space-y-6">
    <section class="warm-card p-5 fade-in-d1" style="overflow-wrap:anywhere">
      <h2 class="text-sm font-bold text-textDark mb-3">Profile Summary</h2>
      <div class="space-y-2 text-sm">
        <div class="flex justify-between gap-2"><span class="text-textMuted">Name</span><a class="text-primary font-medium" href="${pageContext.request.contextPath}/account/profile"><c:out value="${studentName}"/></a></div>
        <div class="flex justify-between"><span class="text-textMuted">Role</span><span class="text-textDark font-medium">Student</span></div>
        <div class="flex justify-between"><span class="text-textMuted">Student ID</span><c:out value="${studentNumber}"/></div>
        <div class="flex justify-between"><span class="text-textMuted">Joined Courses</span><span class="text-textDark font-medium">${coursesCount}</span></div>
        <div class="flex justify-between"><span class="text-textMuted">Status</span><span class="text-primary font-medium">Active</span></div>
      </div>
    </section>
    <section class="warm-card p-5 fade-in-d2">
      <h2 class="text-sm font-bold text-textDark mb-3">Upcoming Deadlines</h2>
      <div class="space-y-3">
        <c:forEach var="item" items="${upcoming}"><div class="flex items-start gap-3" style="overflow-wrap:anywhere"><span class="w-2 h-2 rounded-full bg-accent mt-1.5 shrink-0"></span><div><p class="text-xs font-semibold text-accent"><c:out value="${item.due()}"/></p><a class="text-sm text-textDark" href="${pageContext.request.contextPath}/learning/detail?assignmentId=${item.assignmentId()}"><c:out value="${item.title()}"/></a></div></div></c:forEach>
        <c:if test="${empty upcoming}"><p class="text-xs text-textMuted text-center py-2">No upcoming deadlines.</p></c:if>
      </div>
    </section>
    <section class="warm-card p-5 fade-in-d3">
      <h2 class="text-sm font-bold text-textDark mb-3">Quick Actions</h2>
      <div class="space-y-3">
        <a href="${pageContext.request.contextPath}/courses" class="block p-3 rounded-lg border border-border/60 hover:border-primary hover:bg-cream/40 transition-all"><p class="text-sm font-semibold text-primary">Join a Course</p></a>
        <a href="${pageContext.request.contextPath}/learning" class="block p-3 rounded-lg border border-border/60 hover:border-primary hover:bg-cream/40 transition-all"><p class="text-sm font-semibold text-primary">View My Assignments</p></a>
        <a href="${pageContext.request.contextPath}/student/progress" class="block p-3 rounded-lg border border-border/60 hover:border-accent hover:bg-cream/40 transition-all"><p class="text-sm font-semibold text-accent">Study Statistics</p></a>
      </div>
    </section>
  </div>
</div>
<%@ include file="../learning/end.jspf" %>

<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="course-heading.jspf" %>
<div class="course-stats grid grid-cols-4 gap-5 mb-8 fade-in">
  <div class="warm-card p-5 stat-card"><p class="text-xs text-textMuted mb-1">Enrolled Courses</p><p class="text-2xl font-bold text-primary">${stats.enrolled()}</p><p class="text-xs text-textMuted mt-1">Active enrollment records</p></div>
  <div class="warm-card p-5 stat-card"><p class="text-xs text-textMuted mb-1">Published Assignments</p><p class="text-2xl font-bold text-accent">${stats.published()}</p><p class="text-xs text-textMuted mt-1">Across active enrollments</p></div>
  <div class="warm-card p-5 stat-card"><p class="text-xs text-textMuted mb-1">Completion</p><p class="text-2xl font-bold text-primary">${stats.percent()}%</p><p class="text-xs text-textMuted mt-1">Published work completed</p></div>
  <div class="warm-card p-5 stat-card"><p class="text-xs text-textMuted mb-1">Teaching Assistant</p><p class="text-2xl font-bold text-accent">${stats.assistant()}</p><p class="text-xs text-textMuted mt-1">Assigned courses</p></div>
</div>

<div class="warm-card p-6 mb-6 fade-in-d1">
  <div class="flex items-start justify-between">
    <div class="flex-1 min-w-0">
      <h2 class="text-base font-bold text-textDark mb-1">Join a Course</h2>
      <p class="text-sm text-textMuted mb-4">Enter the invitation code provided by your lecturer.</p>
      <%@ include file="../fragments/feedback.jspf" %>
      <form method="post" action="${pageContext.request.contextPath}/courses/membership">
        <%@ include file="../fragments/csrf.jspf" %>
        <input type="hidden" name="action" value="JOIN">
        <div class="course-join-row flex items-center gap-3">
          <input type="text" name="invitationCode" aria-label="Invitation code" placeholder="Invitation code" maxlength="255" autocomplete="off" autocapitalize="none" spellcheck="false" class="px-4 py-2.5 rounded-lg border border-border bg-cream/40 text-sm text-textDark placeholder:text-textMuted/60 focus:outline-none focus:border-primary focus:ring-1 focus:ring-primary/20 w-[240px] max-w-full" required>
          <button type="submit" class="action-btn action-btn-primary">Join Course</button>
          <button type="reset" class="action-btn action-btn-secondary">Cancel</button>
        </div>
      </form>
      <p class="text-xs text-textMuted mt-3">Invitation codes are case-sensitive. You can withdraw from an active course and keep your existing work.</p>
    </div>
    <div class="float-char ml-4 shrink-0" aria-hidden="true">
      <svg width="36" height="36" viewBox="0 0 18 18" style="image-rendering: pixelated;">
        <rect x="3" y="2" width="12" height="14" fill="#3F5F46"/>
        <rect x="4" y="3" width="10" height="12" fill="#FFF9EF"/>
        <rect x="5" y="5" width="8" height="1" fill="#E2D2BD"/>
        <rect x="5" y="7" width="6" height="1" fill="#E2D2BD"/>
        <rect x="5" y="9" width="7" height="1" fill="#E2D2BD"/>
        <rect x="3" y="2" width="1" height="14" fill="#B76E45"/>
      </svg>
    </div>
  </div>
</div>

<div class="course-toolbar flex flex-wrap items-center justify-between gap-3 mb-6 fade-in-d2">
  <form class="flex items-center gap-3 flex-wrap" method="get" action="${pageContext.request.contextPath}/courses">
    <c:if test="${not empty status}"><input type="hidden" name="status" value="${status}"></c:if>
    <c:if test="${not empty participation}"><input type="hidden" name="participation" value="${participation}"></c:if>
    <div class="relative max-w-full">
      <svg width="16" height="16" fill="none" stroke="#766A5D" stroke-width="2" class="absolute left-3 top-1/2 -translate-y-1/2"><circle cx="7" cy="7" r="5"/><path d="M11 11l3 3"/></svg>
      <input type="search" name="q" aria-label="Search courses" maxlength="150" value="<c:out value='${search}'/>" placeholder="Search courses" class="pl-9 pr-4 py-2 rounded-lg border border-border bg-card text-sm text-textDark placeholder:text-textMuted/60 focus:outline-none focus:border-primary focus:ring-1 focus:ring-primary/20 w-[220px] max-w-full">
    </div>
    <button class="action-btn action-btn-secondary" type="submit">Search</button>
  </form>
  <div class="flex flex-wrap items-center gap-2">
    <c:forEach items="${['All', 'Enrolled', 'Assistant', 'History', 'Archived']}" var="chip">
      <c:set var="chipParticipation" value="${chip eq 'Enrolled' ? 'ENROLLED' : (chip eq 'Assistant' ? 'ASSISTANT' : (chip eq 'History' ? 'HISTORY' : ''))}"/>
      <c:set var="chipStatus" value="${chip eq 'Archived' ? 'ARCHIVED' : ''}"/>
      <c:url var="chipUrl" value="/courses"><c:param name="q" value="${search}"/><c:param name="status" value="${chipStatus}"/><c:param name="participation" value="${chipParticipation}"/></c:url>
      <a class="filter-chip ${participation eq chipParticipation and status eq chipStatus ? 'active' : ''}" href="<c:out value='${chipUrl}'/>">${chip}</a>
    </c:forEach>
  </div>
</div>

<div class="course-grid grid grid-cols-2 gap-5 mb-6">
  <c:forEach items="${entries}" var="entry">
    <c:set var="record" value="${entry.course()}"/>
    <div class="warm-card p-5 course-card fade-in-d2" style="overflow-wrap:anywhere">
      <div class="flex items-start justify-between gap-2 flex-wrap mb-3">
        <div>
          <h3 class="text-sm font-bold text-textDark"><c:out value="${record.courseName()}"/></h3>
          <p class="text-xs text-textMuted mt-0.5 font-pixel" style="font-size:8px;"><c:out value="${record.courseCode().value()}"/> &middot; ${record.courseId().value()}</p>
        </div>
        <div class="flex flex-wrap gap-1">
          <c:if test="${not empty entry.enrollment()}"><span class="badge">${entry.enrollment().name() eq 'ACTIVE' ? 'Enrolled' : entry.enrollment()}</span></c:if>
          <c:if test="${entry.assistant()}"><span class="badge accent">Teaching Assistant</span></c:if>
          <c:if test="${record.status().name() eq 'ARCHIVED'}"><span class="badge accent">Archived</span></c:if>
        </div>
      </div>
      <div class="space-y-2 mb-4">
        <div class="flex justify-between gap-3 text-xs"><span class="text-textMuted">Lecturer</span><span class="text-textDark"><c:out value="${record.lecturerName()}"/></span></div>
        <div class="flex justify-between gap-3 text-xs"><span class="text-textMuted">Semester</span><span class="text-textDark">${record.semester().academicYear().startYear()} ${record.semester().term()}</span></div>
      </div>
      <div class="flex gap-2"><a href="${pageContext.request.contextPath}/courses/detail?courseId=${record.courseId().value()}" class="action-btn action-btn-primary text-xs px-3 py-2">View Course</a></div>
    </div>
  </c:forEach>
</div>
<c:if test="${empty entries}">
  <div class="warm-card p-6 fade-in-d4 opacity-60 border-dashed">
    <div class="flex items-center gap-4 flex-wrap">
      <svg width="32" height="32" viewBox="0 0 16 16" style="image-rendering: pixelated;" class="flex-shrink-0"><rect x="3" y="3" width="10" height="10" fill="#E2D2BD"/><rect x="7" y="5" width="2" height="4" fill="#766A5D"/><rect x="7" y="10" width="2" height="1" fill="#766A5D"/></svg>
      <div><p class="text-sm font-semibold text-textDark">No courses found</p><p class="text-xs text-textMuted mt-0.5">Try another keyword or join a course with an invitation code.</p></div>
      <a class="action-btn action-btn-secondary text-xs px-3 py-2 ml-auto" href="${pageContext.request.contextPath}/courses">Clear Search</a>
    </div>
  </div>
</c:if>
<%@ include file="course-pagination.jspf" %>
<%@ include file="../learning/end.jspf" %>

<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="course-heading.jspf" %>
<c:set var="adminList" value="${viewerRole eq 'ADMIN'}"/>
<c:if test="${adminList}">
  <section class="hero-card fade-in"><p class="eyebrow">COURSE SETUP</p><h2>Create courses and assign registered lecturers.</h2></section>
</c:if>
<section class="stats-grid stats-grid-3 fade-in">
  <c:choose>
    <c:when test="${adminList}">
      <div class="warm-card stat-card"><p class="stat-label">Courses</p><p class="stat-value">${stats.courseCount()}</p><p class="stat-hint">All course records</p></div>
      <div class="warm-card stat-card"><p class="stat-label">Lecturers</p><p class="stat-value accent">${stats.lecturerCount()}</p><p class="stat-hint">Registered lecturer accounts</p></div>
      <div class="warm-card stat-card"><p class="stat-label">Enrollments</p><p class="stat-value accent">${stats.activeEnrollmentCount()}</p><p class="stat-hint">Active enrollment records</p></div>
    </c:when>
    <c:otherwise>
      <div class="warm-card stat-card"><p class="stat-label">Teaching Courses</p><p class="stat-value">${stats.courseCount()}</p><p class="stat-hint">Assigned course records</p></div>
      <div class="warm-card stat-card"><p class="stat-label">Enrollments</p><p class="stat-value accent">${stats.activeEnrollmentCount()}</p><p class="stat-hint">Active enrollment records</p></div>
      <div class="warm-card stat-card"><p class="stat-label">Published Assignments</p><p class="stat-value">${stats.publishedAssignmentCount()}</p><p class="stat-hint">Across assigned courses</p></div>
    </c:otherwise>
  </c:choose>
</section>
<c:if test="${not create}"><%@ include file="../fragments/feedback.jspf" %></c:if>
<section class="panel-grid" style="margin-top:24px">
  <div class="warm-card fade-in-d2">
    <div class="row-between" style="align-items:center;margin-bottom:16px">
      <h2 style="margin:0">${adminList ? 'Courses' : 'Course List'}</h2>
      <c:choose>
        <c:when test="${create}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses">Cancel</a></c:when>
        <c:otherwise><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses/new#course-form">Add Course</a></c:otherwise>
      </c:choose>
    </div>
    <%@ include file="course-filters.jspf" %>
    <div class="${adminList ? 'table-like' : 'course-list-stack table-like'}">
      <c:forEach items="${entries}" var="entry">
        <c:set var="record" value="${entry.course()}"/>
        <c:choose>
          <c:when test="${adminList}">
            <a class="soft-card course-row" style="overflow-wrap:anywhere" href="${pageContext.request.contextPath}/courses/detail?courseId=${record.courseId().value()}">
              <div><p class="strong-title"><c:out value="${record.courseName()}"/></p><p class="muted"><c:out value="${record.courseCode().value()}"/> &middot; ${record.semester().academicYear().startYear()} ${record.semester().term()} &middot; ID ${record.courseId().value()}</p></div>
              <span class="muted"><c:out value="${record.lecturerName()}"/></span>
              <div><span class="badge">${record.activeEnrollmentCount()} students</span> <c:if test="${record.status().name() eq 'ARCHIVED'}"><span class="badge accent">Archived</span></c:if></div>
            </a>
          </c:when>
          <c:otherwise>
            <div class="soft-card" style="overflow-wrap:anywhere">
              <div class="row-between"><h2><c:out value="${record.courseName()}"/></h2><span class="badge"><c:out value="${record.courseCode().value()}"/></span></div>
              <p class="muted">${record.semester().academicYear().startYear()} ${record.semester().term()} &middot; ${record.activeEnrollmentCount()} active enrollments &middot; ID ${record.courseId().value()}</p>
              <c:if test="${record.status().name() eq 'ARCHIVED'}"><span class="badge accent">Archived</span></c:if>
              <c:if test="${entry.possible() gt 0}">
                <div class="progress-track" style="margin:12px 0"><div class="progress-fill" style="--target-width:${entry.percent()}%"></div></div>
                <span class="muted">${entry.percent()}% of published work completed by active enrollments</span>
              </c:if>
              <div class="row-between" style="margin-top:18px"><a class="action-btn action-btn-primary" href="${pageContext.request.contextPath}/courses/detail?courseId=${record.courseId().value()}">View Course</a></div>
            </div>
          </c:otherwise>
        </c:choose>
      </c:forEach>
      <c:if test="${empty entries}"><div class="soft-card"><p class="muted">No courses found.</p></div></c:if>
    </div>
    <%@ include file="course-pagination.jspf" %>
  </div>
  <c:if test="${create}">
    <aside class="warm-card fade-in-d3" id="course-form" style="scroll-margin-top:130px">
      <%@ include file="../fragments/feedback.jspf" %>
      <%@ include file="course-fields.jspf" %>
    </aside>
  </c:if>
</section>
<%@ include file="../learning/end.jspf" %>

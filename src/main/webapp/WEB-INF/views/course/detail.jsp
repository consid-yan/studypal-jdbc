<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="course-heading.jspf" %>
<%@ include file="course-banner.jspf" %>
<section class="panel-grid">
  <div class="warm-card fade-in-d1">
    <div class="row-between"><h2>Course Information</h2>
      <span class="badge ${course.status().name() eq 'ARCHIVED' ? 'accent' : ''}">${course.status()}</span>
    </div>
    <div class="table-like">
      <div class="soft-card"><p class="muted">Responsible Lecturer</p><p class="strong-title" style="overflow-wrap:anywhere"><c:out value="${overview.entry().course().lecturerName()}"/></p></div>
      <div class="soft-card"><p class="muted">Description</p><p style="white-space:pre-wrap;overflow-wrap:anywhere"><c:out value="${course.description().orElse('No description provided.')}"/></p></div>
      <c:choose>
        <c:when test="${viewerRole eq 'STUDENT'}">
          <c:if test="${not empty overview.entry().enrollment()}"><div class="soft-card"><p class="muted">Your enrollment</p><span class="badge">${overview.entry().enrollment()}</span></div></c:if>
          <c:if test="${overview.entry().assistant()}"><div class="soft-card"><span class="badge accent">Teaching Assistant</span></div></c:if>
        </c:when>
        <c:otherwise><div class="soft-card"><p class="muted">Active enrollment records</p><p class="strong-title">${overview.entry().course().activeEnrollmentCount()}</p></div></c:otherwise>
      </c:choose>
      <c:if test="${viewerRole ne 'STUDENT' or overview.entry().assistant() or overview.entry().enrollment().name() eq 'ACTIVE'}">
        <div class="soft-card"><p class="muted">Published assignments</p><p class="strong-title">${overview.entry().published()}</p></div>
      </c:if>
      <c:if test="${overview.entry().possible() gt 0}"><div class="soft-card"><p class="muted">Published work completed</p>
        <div class="progress-track" style="margin:12px 0"><div class="progress-fill" style="--target-width:${overview.entry().percent()}%"></div></div>
        <p class="strong-title">${overview.entry().completed()} / ${overview.entry().possible()} (${overview.entry().percent()}%)</p>
      </div></c:if>
      <c:if test="${course.status().name() eq 'ARCHIVED'}">
        <div class="soft-card"><span class="badge accent">Read-only</span><p class="muted">Archived on <c:out value="${course.archivedAt().orElse(null)}"/>. Authorized course history remains available.</p></div>
      </c:if>
    </div>
  </div>
  <aside class="warm-card fade-in-d2">
    <h2>Course Actions</h2>
    <div class="form-stack">
      <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses">Back to courses</a>
      <c:if test="${viewerRole eq 'STUDENT'}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/learning?courseId=${courseId}">My Assignments</a></c:if>
      <c:if test="${viewerRole eq 'LECTURER' or overview.entry().assistant()}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/assignments?courseId=${courseId}">${overview.entry().assistant() ? 'Teaching Assignments' : 'Assignments'}</a></c:if>
      <c:if test="${overview.canReadRoster()}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses/members?courseId=${courseId}">Course Membership</a></c:if>
      <c:if test="${overview.canEdit()}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses/edit?courseId=${courseId}">Edit Course</a></c:if>
      <c:if test="${overview.canEdit() and overview.administrator()}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses/transfer?courseId=${courseId}">Reassign Lecturer</a></c:if>
      <c:if test="${overview.canEdit() and overview.responsible()}">
        <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses/invitation?courseId=${courseId}">Manage Invitation</a>
        <p class="muted">Archiving is permanent. It clears the invitation and makes the course, membership, assignments, and learning records read-only. Existing enrollments and assistants are retained.</p>
        <form method="post" action="${pageContext.request.contextPath}/courses/archive">
          <%@ include file="../fragments/csrf.jspf" %>
          <input type="hidden" name="courseId" value="${courseId}">
          <button class="action-btn action-btn-danger" type="submit" data-confirm="Archive this course permanently?">Archive Course</button>
        </form>
      </c:if>
      <c:if test="${course.status().name() eq 'ACTIVE' and overview.entry().enrollment().name() eq 'ACTIVE'}">
        <form method="post" action="${pageContext.request.contextPath}/courses/membership">
          <%@ include file="../fragments/csrf.jspf" %>
          <input type="hidden" name="courseId" value="${courseId}">
          <button class="action-btn action-btn-danger" type="submit" name="action" value="WITHDRAW" data-confirm="Withdraw from this course? Your existing work will be kept.">Withdraw</button>
        </form>
      </c:if>
    </div>
  </aside>
</section>
<%@ include file="../learning/end.jspf" %>

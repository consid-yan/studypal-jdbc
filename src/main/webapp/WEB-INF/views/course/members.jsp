<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="course-heading.jspf" %>
<%@ include file="course-banner.jspf" %>
<section class="panel-grid">
  <div class="warm-card fade-in-d1">
    <h2>${group eq 'ASSISTANTS' ? 'Teaching Assistants' : (roster.canViewHistory() ? 'Student Enrollments' : 'Active Students')}</h2>
    <c:if test="${group eq 'ENROLLMENTS' and roster.canViewHistory()}">
      <form class="filter-bar" method="get" action="${pageContext.request.contextPath}/courses/members">
        <input type="hidden" name="courseId" value="${courseId}">
        <div><label for="enrollmentStatus">Enrollment Status</label><select id="enrollmentStatus" name="enrollmentStatus">
          <option value="">All statuses</option>
          <c:forEach items="${enrollmentStatuses}" var="state"><option value="${state}" ${enrollmentStatus eq state.name() ? 'selected' : ''}>${state}</option></c:forEach>
        </select></div>
        <button class="action-btn action-btn-secondary" type="submit">Apply</button>
      </form>
    </c:if>
    <div class="table-like">
      <c:forEach items="${roster.page().entries()}" var="member">
        <div class="soft-card user-row" style="overflow-wrap:anywhere">
          <div class="user-meta"><p class="strong-title"><c:out value="${member.fullName()}"/></p><span class="muted">Student account ${member.id().value()}</span></div>
          <div>
            <c:if test="${group eq 'ASSISTANTS'}"><span class="badge accent">Teaching Assistant</span></c:if>
            <c:if test="${roster.canViewHistory() and not empty member.enrollmentStatus()}"><span class="badge">Enrollment ${member.enrollmentStatus()}</span></c:if>
            <c:if test="${not empty member.accountStatus()}"><span class="badge ${member.accountStatus().name() eq 'DISABLED' ? 'accent' : 'muted'}">Account ${member.accountStatus()}</span></c:if>
          </div>
          <c:if test="${roster.canViewHistory()}">
            <span class="muted">${group eq 'ASSISTANTS' ? 'Appointed' : 'Enrolled'} <c:out value="${member.since()}"/></span>
            <c:if test="${not empty member.endedAt()}"><span class="muted">Ended <c:out value="${member.endedAt()}"/></span></c:if>
          </c:if>
          <c:if test="${roster.canManage() and ((group eq 'ASSISTANTS' and overview.responsible()) or (group eq 'ENROLLMENTS' and member.enrollmentStatus().name() ne 'WITHDRAWN'))}">
            <form class="button-row" method="post" action="${pageContext.request.contextPath}/courses/membership">
              <%@ include file="../fragments/csrf.jspf" %>
              <input type="hidden" name="courseId" value="${courseId}"><input type="hidden" name="studentId" value="${member.id().value()}">
              <c:choose>
                <c:when test="${group eq 'ASSISTANTS'}"><button class="action-btn action-btn-danger" name="action" value="REVOKE" type="submit" data-confirm="Revoke this assistant appointment?">Revoke Appointment</button></c:when>
                <c:when test="${member.enrollmentStatus().name() eq 'REMOVED'}"><button class="action-btn action-btn-secondary" name="action" value="REINSTATE" type="submit" data-confirm="Reinstate this enrollment? The account status will stay as displayed.">Reinstate Enrollment</button></c:when>
                <c:otherwise><button class="action-btn action-btn-danger" name="action" value="REMOVE" type="submit" data-confirm="Remove this enrollment? Existing learning history will be kept.">Remove Enrollment</button></c:otherwise>
              </c:choose>
            </form>
          </c:if>
        </div>
      </c:forEach>
      <c:if test="${empty roster.page().entries()}"><p class="muted">No membership records found.</p></c:if>
    </div>
    <c:if test="${not empty roster.page().nextAfter() or not empty after}">
      <div class="button-row" style="margin-top:16px">
        <c:url var="firstMembers" value="/courses/members"><c:param name="courseId" value="${courseId}"/><c:param name="group" value="${group}"/><c:param name="enrollmentStatus" value="${enrollmentStatus}"/></c:url>
        <c:if test="${not empty after}"><a class="action-btn action-btn-secondary" href="<c:out value='${firstMembers}'/>">First page</a></c:if>
        <c:if test="${not empty roster.page().nextAfter()}">
          <c:url var="nextMembers" value="/courses/members"><c:param name="courseId" value="${courseId}"/><c:param name="group" value="${group}"/><c:param name="enrollmentStatus" value="${enrollmentStatus}"/><c:param name="after" value="${roster.page().nextAfter()}"/></c:url>
          <a class="action-btn action-btn-secondary" href="<c:out value='${nextMembers}'/>">Next page</a>
        </c:if>
      </div>
    </c:if>
  </div>
  <aside class="warm-card fade-in-d2">
    <h2>Membership</h2>
    <div class="form-stack">
      <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses/detail?courseId=${courseId}">Back to course</a>
      <c:if test="${roster.canViewHistory()}">
        <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses/members?courseId=${courseId}${group eq 'ASSISTANTS' ? '' : '&amp;group=ASSISTANTS'}">${group eq 'ASSISTANTS' ? 'Student Enrollments' : 'Teaching Assistants'}</a>
        <c:if test="${roster.canManage() and overview.responsible()}"><a class="action-btn action-btn-primary" href="${pageContext.request.contextPath}/courses/assistants?courseId=${courseId}">Appoint Assistant</a></c:if>
      </c:if>
      <c:if test="${course.status().name() eq 'ARCHIVED'}"><p class="muted">Archived course membership is read-only.</p></c:if>
    </div>
  </aside>
</section>
<%@ include file="../learning/end.jspf" %>

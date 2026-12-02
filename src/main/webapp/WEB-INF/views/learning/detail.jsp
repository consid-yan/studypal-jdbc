<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<%@ include file="assignment-heading.jspf" %>
<div class="detail-stats learning-grid grid grid-cols-3 gap-5 mb-8 fade-in-d1">
  <div class="warm-card p-5 detail-card" style="overflow-wrap:anywhere">
    <p class="text-xs text-textMuted mb-1">Course</p>
    <a class="text-2xl font-bold text-primary" href="${pageContext.request.contextPath}/courses/detail?courseId=${learning.courseId().value()}"><c:out value="${learning.courseCode()}"/></a>
    <p class="text-xs text-textMuted mt-1"><c:out value="${learning.courseName()}"/></p>
  </div>
  <div class="warm-card p-5 detail-card" style="overflow-wrap:anywhere">
    <p class="text-xs text-textMuted mb-1">Deadline</p>
    <p class="text-xl font-bold text-accent"><c:out value="${deadline}"/></p>
    <p class="text-xs text-textMuted mt-1">Asia/Singapore</p>
  </div>
  <div class="warm-card p-5 detail-card">
    <p class="text-xs text-textMuted mb-1">My Assignment Progress</p>
    <c:set var="progressState" value="${learning.status().name()}"/><%@ include file="status.jspf" %>
    <c:if test="${not empty timing}"><p class="text-xs text-textMuted mt-1"><c:out value="${timing}"/></p></c:if>
    <c:if test="${not empty completedAt}"><p class="text-xs text-textMuted mt-1">Completed <c:out value="${completedAt}"/></p></c:if>
  </div>
</div>
<div class="detail-grid grid grid-cols-3 gap-6">
  <div class="detail-primary col-span-2 space-y-6">
    <section class="warm-card p-6 fade-in-d2">
      <div class="flex justify-between items-center flex-wrap gap-3 mb-4">
        <h2 class="text-base font-bold text-textDark">My Learning Steps</h2>
        <c:if test="${learning.writable()}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/learning/steps/new?assignmentId=${assignmentLinkId}">Add Learning Step</a></c:if>
      </div>
      <c:if test="${not empty steps}">
        <p class="text-xs text-textMuted mb-2">${finishedSteps} of ${steps.size()} private steps completed</p>
        <div class="h-2 bg-border/60 rounded-full overflow-hidden mb-4" role="progressbar" aria-label="Private learning step completion" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${stepPercent}"><div class="h-full bg-primary rounded-full progress-bar" style="--target-width:${stepPercent}%"></div></div>
      </c:if>
      <div class="space-y-3">
        <c:forEach var="step" items="${steps}"><%@ include file="step-card.jspf" %></c:forEach>
        <c:if test="${empty steps}"><p class="text-xs text-textMuted text-center py-4">No private learning steps.</p></c:if>
      </div>
    </section>
    <section class="warm-card p-6 fade-in-d3">
      <h2 class="text-base font-bold text-textDark mb-4">Feedback on Your Progress</h2>
      <div class="table-like">
        <c:forEach var="entry" items="${studentFeedback}">
          <article class="soft-card" style="overflow-wrap:anywhere">
            <p class="strong-title"><c:out value="${entry.author()}"/></p>
            <%@ include file="../assignment/feedback-content.jspf" %>
          </article>
        </c:forEach>
        <c:if test="${empty studentFeedback}"><p class="text-xs text-textMuted text-center py-4">No teaching feedback yet.</p></c:if>
      </div>
    </section>
  </div>
  <aside class="space-y-6">
    <section class="warm-card p-5 fade-in-d2">
      <h2 class="text-sm font-bold text-textDark mb-3">Task Status</h2>
      <div class="space-y-3">
        <c:if test="${learning.status().name() eq 'BLOCKED'}">
          <div><p class="text-xs text-textMuted">Blocker reason (visible to authorized teaching staff)</p>
            <p class="text-sm learning-text"><c:out value="${empty learning.blockerReason() ? 'No reason provided.' : learning.blockerReason()}"/></p></div>
        </c:if>
        <c:if test="${learning.writable()}"><a class="action-btn action-btn-primary" href="${pageContext.request.contextPath}/learning/progress?assignmentId=${assignmentLinkId}">Update Progress</a></c:if>
        <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/learning?courseId=${learning.courseId().value()}">Course Assignments</a>
      </div>
    </section>
    <section class="warm-card p-5 fade-in-d3" id="private-notes">
      <h2 class="text-sm font-bold text-textDark mb-2">Private Notes</h2>
      <p class="text-xs text-textMuted mb-3">Only you can see these notes.</p>
      <c:choose>
        <c:when test="${learning.writable()}">
          <form class="form-stack learning-form" method="post" action="${pageContext.request.contextPath}/learning/progress/notes">
            <%@ include file="../fragments/csrf.jspf" %>
            <input type="hidden" name="progressId" value="${learning.progressId().value()}">
            <textarea name="notes" aria-label="Private Notes" rows="4"><c:out value="${learning.notes()}"/></textarea>
            <div><button class="action-btn action-btn-primary" type="submit">Save Notes</button></div>
          </form>
        </c:when>
        <c:otherwise><p class="text-sm learning-text"><c:out value="${empty learning.notes() ? 'No private notes.' : learning.notes()}"/></p></c:otherwise>
      </c:choose>
    </section>
    <c:if test="${learning.writable()}">
      <section class="warm-card p-5 fade-in-d3">
        <h2 class="text-sm font-bold text-textDark mb-2">AI Learning Suggestions</h2>
        <p class="text-xs text-textMuted mb-3">Request suggestions using the assignment title and description, then review them before adding any steps.</p>
        <form method="post" action="${pageContext.request.contextPath}/learning/plan/generate" data-loading-message="Requesting suggestions&hellip;">
          <%@ include file="../fragments/csrf.jspf" %>
          <input type="hidden" name="assignmentId" value="${assignmentLinkId}">
          <button class="action-btn action-btn-secondary" type="submit">Request AI Suggestions</button>
          <p class="text-xs text-textMuted mt-2" data-loading-status role="status"></p>
        </form>
      </section>
    </c:if>
  </aside>
</div>
<%@ include file="end.jspf" %>

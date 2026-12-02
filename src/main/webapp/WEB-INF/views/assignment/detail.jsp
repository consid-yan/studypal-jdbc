<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<%@ include file="../fragments/feedback.jspf" %>
<section class="hero-card fade-in" style="overflow-wrap:anywhere">
  <p class="eyebrow"><c:out value="${courseName}"/> &middot; <c:out value="${courseCode}"/></p>
  <h2><c:out value="${assignment.title()}"/></h2>
</section>
<section class="management-grid" style="margin-top:24px">
  <div class="warm-card fade-in-d2">
    <div class="row-between" style="flex-wrap:wrap;gap:8px"><h2>Assignment Information</h2>
      <span class="badge ${assignment.status() eq 'CANCELLED' ? 'accent' : ''}">${assignment.status()}</span></div>
    <div class="table-like">
      <div class="soft-card"><p class="muted">Description</p><p style="white-space:pre-wrap;overflow-wrap:anywhere"><c:out value="${empty assignment.description() ? 'No description provided.' : assignment.description()}"/></p></div>
      <div class="soft-card"><p class="muted">Deadline (Asia/Singapore)</p><p class="strong-title"><c:out value="${assignment.deadline()}"/></p></div>
      <div class="soft-card"><p class="muted">Importance</p><span class="badge ${assignment.importance().name() eq 'VERY_HIGH' ? 'accent' : assignment.importance().name() eq 'VERY_LOW' ? 'muted' : ''}">${assignment.importance().name().replace('_', ' ')}</span></div>
      <c:if test="${not empty creator}"><div class="soft-card"><p class="muted">Creator</p><p class="strong-title" style="overflow-wrap:anywhere"><c:out value="${creator}"/></p></div></c:if>
      <c:if test="${archived or assignment.status() eq 'CANCELLED'}"><div class="soft-card"><span class="badge accent">Read-only</span>
        <p class="muted">History remains available to authorized users.</p></div></c:if>
    </div>
  </div>
  <aside class="warm-card fade-in-d3">
    <h2>Assignment Actions</h2>
    <div class="form-stack">
      <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/assignments?courseId=${courseId}">Back to Assignments</a>
      <c:if test="${viewerRole eq 'STUDENT'}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/learning/detail?assignmentId=${assignment.id()}">My Learning Record</a></c:if>
      <c:if test="${teachingAssistant}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/learning?courseId=${courseId}">My Learning Records</a></c:if>
      <c:if test="${actions.progress()}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/assignments/progress?assignmentId=${assignment.id()}">${assignment.status() eq 'CANCELLED' ? 'View Progress History' : 'View Student Progress'}</a></c:if>
      <c:if test="${actions.editDraft()}">
        <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/assignments/edit?assignmentId=${assignment.id()}">Edit Draft</a>
        <form method="post" action="${pageContext.request.contextPath}/assignments/delete">
          <%@ include file="../fragments/csrf.jspf" %>
          <input type="hidden" name="assignmentId" value="${assignment.id()}">
          <button class="action-btn action-btn-danger" type="submit" data-confirm="Delete this draft permanently?">Delete Draft</button>
        </form>
      </c:if>
      <c:if test="${actions.publish()}">
        <p class="muted">Publication makes the assignment available to enrolled students and initializes their formal progress records.</p>
        <form method="post" action="${pageContext.request.contextPath}/assignments/publish">
          <%@ include file="../fragments/csrf.jspf" %>
          <input type="hidden" name="assignmentId" value="${assignment.id()}">
          <button class="action-btn action-btn-primary" type="submit" data-confirm="Publish this assignment for enrolled students and initialize their progress records?">Publish Assignment</button>
        </form>
      </c:if>
      <c:if test="${actions.revise()}">
        <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/assignments/revise?assignmentId=${assignment.id()}">Revise Assignment</a>
        <p class="muted">Cancellation is permanent. Students can no longer change progress. Existing progress and learning records are preserved, and authorized users can still read historical feedback. The assignment is excluded from current progress statistics and cannot be republished.</p>
        <form method="post" action="${pageContext.request.contextPath}/assignments/cancel">
          <%@ include file="../fragments/csrf.jspf" %>
          <input type="hidden" name="assignmentId" value="${assignment.id()}">
          <button class="action-btn action-btn-danger" type="submit" data-confirm="Cancel this assignment permanently? Students can no longer update progress. Existing progress, learning records, and historical feedback are retained. This assignment is excluded from current statistics and cannot be republished.">Cancel Assignment</button>
        </form>
      </c:if>
    </div>
  </aside>
</section>
<c:if test="${not empty studentFeedback}">
  <section class="warm-card fade-in-d2" style="margin-top:24px">
    <h2>Feedback on Your Progress</h2>
    <div class="table-like">
      <c:forEach var="entry" items="${studentFeedback}">
        <article class="soft-card">
          <p class="strong-title" style="overflow-wrap:anywhere"><c:out value="${entry.author()}"/></p>
          <%@ include file="feedback-content.jspf" %>
        </article>
      </c:forEach>
    </div>
  </section>
</c:if>
<%@ include file="../learning/end.jspf" %>

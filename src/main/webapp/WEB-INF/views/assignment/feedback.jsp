<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<%@ include file="../fragments/feedback.jspf" %>
<section class="hero-card fade-in" style="overflow-wrap:anywhere">
  <p class="eyebrow"><c:out value="${scope.assignmentTitle()}"/></p>
  <h2><c:out value="${scope.studentName()}"/></h2>
</section>
<section class="panel-grid" style="margin-top:24px">
  <div class="warm-card fade-in-d2">
    <h2>Feedback</h2>
    <div class="table-like">
      <c:forEach var="entry" items="${feedback}">
        <article class="soft-card">
          <div class="row-between" style="flex-wrap:wrap;gap:8px">
            <p class="strong-title" style="min-width:0;overflow-wrap:anywhere"><c:out value="${entry.author()}"/></p>
            <span class="badge ${entry.editable() ? '' : 'accent'}">${entry.editable() ? 'Editable' : 'Read-only'}</span>
          </div>
          <%@ include file="feedback-content.jspf" %>
          <c:if test="${entry.editable()}">
            <form method="post" action="${pageContext.request.contextPath}/assignments/feedback/delete" class="form-actions" style="flex-wrap:wrap">
              <%@ include file="../fragments/csrf.jspf" %>
              <input type="hidden" name="progressId" value="${progressId}">
              <input type="hidden" name="feedbackId" value="${entry.id()}">
              <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/assignments/feedback/edit?progressId=${progressId}&amp;feedbackId=${entry.id()}">Edit Feedback</a>
              <button class="action-btn action-btn-danger" type="submit" data-confirm="Delete this feedback permanently?">Delete Feedback</button>
            </form>
          </c:if>
        </article>
      </c:forEach>
      <c:if test="${empty feedback}"><div class="soft-card"><p class="muted">No feedback has been added.</p></div></c:if>
    </div>
  </div>
  <aside class="warm-card fade-in-d3">
    <c:choose>
      <c:when test="${scope.writable()}">
        <h2>${empty selected ? 'Add Feedback' : 'Edit Feedback'}</h2>
        <form class="form-stack" method="post" action="${pageContext.request.contextPath}/assignments/feedback${empty selected ? '' : '/edit'}">
          <%@ include file="../fragments/csrf.jspf" %>
          <input type="hidden" name="progressId" value="${progressId}">
          <c:if test="${not empty selected}"><input type="hidden" name="feedbackId" value="${selected.id().value()}"></c:if>
          <div><label for="feedback-content">Feedback Content</label>
            <textarea id="feedback-content" name="content" required><c:out value="${empty selected ? '' : selected.content()}"/></textarea></div>
          <div class="form-actions" style="flex-wrap:wrap">
            <button class="action-btn action-btn-primary" type="submit">Save Feedback</button>
            <c:if test="${not empty selected}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/assignments/feedback?progressId=${progressId}">Cancel Edit</a></c:if>
          </div>
        </form>
      </c:when>
      <c:otherwise>
        <h2>Feedback History</h2>
        <div class="soft-card"><span class="badge accent">Read-only</span><p class="muted">These records are retained for authorized historical access.</p></div>
      </c:otherwise>
    </c:choose>
    <a class="action-btn action-btn-secondary" style="margin-top:12px" href="${pageContext.request.contextPath}/assignments/progress?assignmentId=${scope.assignmentId().value()}">Back to Student Progress</a>
  </aside>
</section>
<%@ include file="../learning/end.jspf" %>

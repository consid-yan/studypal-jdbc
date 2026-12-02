<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<%@ include file="assignment-heading.jspf" %>
<div class="detail-grid learning-grid grid grid-cols-3 gap-6">
  <section class="warm-card p-6 detail-primary col-span-2 fade-in-d2">
    <h2 class="text-base font-bold text-textDark mb-4">Formal Assignment Progress</h2>
    <c:set var="progressState" value="${learning.status().name()}"/><%@ include file="status.jspf" %>
    <c:if test="${not empty timing}"><p class="text-sm text-textMuted mt-2"><c:out value="${timing}"/></p></c:if>
    <c:if test="${not empty completedAt}"><p class="text-sm text-textMuted mt-2">Completed <c:out value="${completedAt}"/></p></c:if>
    <form class="flex flex-wrap gap-3 mt-4" method="post" action="${pageContext.request.contextPath}/learning/progress">
      <%@ include file="../fragments/csrf.jspf" %>
      <input type="hidden" name="progressId" value="${learning.progressId().value()}">
      <c:if test="${learning.status().name() ne 'IN_PROGRESS'}"><button class="action-btn action-btn-secondary" type="submit" name="action" value="IN_PROGRESS">${learning.status().isCompleted() ? 'Reopen Assignment' : 'Mark In Progress'}</button></c:if>
      <c:if test="${not learning.status().isCompleted()}"><button class="action-btn action-btn-primary" type="submit" name="action" value="COMPLETED">Complete Assignment</button></c:if>
    </form>
    <a class="action-btn action-btn-secondary mt-4" href="${pageContext.request.contextPath}/learning/detail?assignmentId=${assignmentLinkId}">Back to Assignment</a>
  </section>
  <section class="warm-card p-5 fade-in-d3" id="blocker">
    <h2 class="text-sm font-bold text-textDark mb-2">Report a Blocker</h2>
    <p class="text-xs text-textMuted mb-3">A blocker reason is optional and may be visible to authorized teaching staff. Use Private Notes for personal details.</p>
    <form class="form-stack learning-form" method="post" action="${pageContext.request.contextPath}/learning/progress">
      <%@ include file="../fragments/csrf.jspf" %>
      <input type="hidden" name="progressId" value="${learning.progressId().value()}">
      <input type="hidden" name="action" value="BLOCKED">
      <label for="blockerReason">Blocker reason</label>
      <textarea name="blockerReason" id="blockerReason" rows="4"><c:out value="${learning.blockerReason()}"/></textarea>
      <div><button class="action-btn action-btn-primary" type="submit">${learning.status().name() eq 'BLOCKED' ? 'Update Blocker' : 'Mark Blocked'}</button></div>
    </form>
  </section>
</div>
<%@ include file="end.jspf" %>

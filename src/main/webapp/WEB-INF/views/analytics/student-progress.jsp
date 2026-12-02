<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<%@ include file="totals.jspf" %>
<div class="space-y-6">
  <%@ include file="course-progress.jspf" %>
  <%@ include file="status-chart.jspf" %>
  <section class="warm-card p-6 fade-in-d3">
    <h2 class="text-base font-bold text-textDark mb-4">Published Assignments</h2>
    <c:set var="assignmentRows" value="${currentAssignments}"/>
    <%@ include file="../learning/assignment-rows.jspf" %>
    <c:if test="${empty assignmentRows}"><p class="text-xs text-textMuted text-center py-4">No current assignments.</p></c:if>
  </section>
</div>
<%@ include file="../learning/end.jspf" %>

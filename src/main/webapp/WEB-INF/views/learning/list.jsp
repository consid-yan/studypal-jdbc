<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<div class="task-toolbar flex items-center gap-3 flex-wrap mb-6">
  <c:if test="${not empty courseId}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses/detail?courseId=${courseId}">Course Details</a></c:if>
  <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}${empty courseId ? '/courses' : '/learning'}">${empty courseId ? 'My Courses' : 'All My Assignments'}</a>
  <a class="action-btn action-btn-secondary" href="#history">Learning History</a>
</div>
<section class="warm-card p-6 mb-6 fade-in">
  <h2 class="text-base font-bold text-textDark mb-4">Current Assignments<c:if test="${not empty courseName}"> &middot; <c:out value="${courseName}"/></c:if></h2>
  <c:set var="assignmentRows" value="${currentAssignments}"/>
  <%@ include file="assignment-rows.jspf" %>
  <c:if test="${empty assignmentRows}"><p class="text-xs text-textMuted text-center py-4">No current assignments.</p></c:if>
</section>
<section class="warm-card p-6 fade-in-d2" id="history">
  <h2 class="text-base font-bold text-textDark mb-4">Learning History</h2>
  <c:set var="assignmentRows" value="${historicalAssignments}"/>
  <%@ include file="assignment-rows.jspf" %>
  <c:if test="${empty assignmentRows}"><p class="text-xs text-textMuted text-center py-4">No historical learning records.</p></c:if>
</section>
<%@ include file="end.jspf" %>

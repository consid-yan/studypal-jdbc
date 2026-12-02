<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<%@ include file="../fragments/feedback.jspf" %>
<c:choose>
  <c:when test="${empty courseId}">
    <section class="warm-card fade-in">
      <h2>Choose a Course</h2>
      <div class="table-like">
        <c:forEach var="item" items="${courses}">
          <div class="soft-card course-row">
            <div style="min-width:0;overflow-wrap:anywhere"><p class="strong-title"><c:out value="${item.courseName()}"/></p>
              <p class="muted"><c:out value="${item.courseCode().value()}"/> &middot; Course #${item.courseId().value()}</p></div>
            <span class="badge ${item.status().name() eq 'ARCHIVED' ? 'accent' : ''}">${item.status().name()}</span>
            <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/assignments?courseId=${item.courseId().value()}">View Assignments</a>
          </div>
        </c:forEach>
        <c:if test="${empty courses}"><div class="soft-card"><p class="muted">No courses are available.</p></div></c:if>
      </div>
    </section>
  </c:when>
  <c:otherwise>
    <section class="warm-card fade-in">
      <div class="row-between" style="flex-wrap:wrap;gap:12px">
        <div style="min-width:0;overflow-wrap:anywhere"><p class="eyebrow"><c:out value="${courseCode}"/></p>
          <h2><c:out value="${courseName}"/></h2></div>
        <div class="form-actions" style="flex-wrap:wrap">
          <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses/detail?courseId=${courseId}">Course Details</a>
          <c:if test="${viewerRole eq 'STUDENT' or teachingAssistant}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/learning?courseId=${courseId}">My Learning Records</a></c:if>
        </div>
      </div>
    </section>
    <c:if test="${canCreate}"><div style="margin-top:24px"><%@ include file="requirements-form.jspf" %></div></c:if>
    <c:forEach var="group" items="${groups}">
      <c:if test="${not empty group.rows() or group.status() eq 'PUBLISHED'}">
        <section class="warm-card fade-in-d2" style="margin-top:24px">
          <h2><c:out value="${group.title()}"/></h2>
          <div class="table-like">
            <c:forEach var="item" items="${group.rows()}">
                <div class="soft-card table-row">
                  <div style="min-width:0;overflow-wrap:anywhere"><p class="strong-title"><c:out value="${item.title()}"/></p>
                    <p class="muted"><c:out value="${courseName}"/></p></div>
                  <span class="muted" style="min-width:0;overflow-wrap:anywhere"><c:out value="${item.deadline()}"/></span>
                  <span class="badge ${item.importance().name() eq 'VERY_HIGH' ? 'accent' : item.importance().name() eq 'VERY_LOW' ? 'muted' : ''}">${item.importance().name().replace('_', ' ')}</span>
                  <span class="badge ${item.status() eq 'CANCELLED' ? 'accent' : ''}">${item.status()}</span>
                  <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/assignments/detail?assignmentId=${item.id()}">View</a>
                </div>
            </c:forEach>
            <c:if test="${empty group.rows()}"><div class="soft-card"><p class="muted" style="text-align:center;padding:20px">No published assignments yet.</p></div></c:if>
          </div>
        </section>
      </c:if>
    </c:forEach>
  </c:otherwise>
</c:choose>
<%@ include file="../learning/end.jspf" %>

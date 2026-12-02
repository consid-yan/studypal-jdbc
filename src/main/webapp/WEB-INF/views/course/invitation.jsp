<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="course-heading.jspf" %>
<%@ include file="course-banner.jspf" %>
<section class="panel-grid">
  <div class="warm-card fade-in-d1">
    <h2>Course Invitation</h2>
    <c:choose>
      <c:when test="${course.status().name() eq 'ARCHIVED'}"><p class="muted">This course is archived and has no active invitation.</p></c:when>
      <c:otherwise>
        <c:if test="${not empty invitationCode}">
          <div class="soft-card" style="margin-bottom:16px"><p class="muted">Current code</p>
            <p class="strong-title" style="overflow-wrap:anywhere"><code id="current-invitation"><c:out value="${invitationCode}"/></code></p>
            <p class="muted"><c:out value="${expiration}"/></p>
          </div>
        </c:if>
        <p class="muted">Students can reuse this case-sensitive code until it expires or is replaced or revoked.</p>
        <form class="form-stack" method="post" action="${pageContext.request.contextPath}/courses/invitation">
          <%@ include file="../fragments/csrf.jspf" %>
          <input type="hidden" name="courseId" value="${courseId}">
          <div><label for="expiresAt">Expiration (optional, Asia/Singapore &middot; UTC+08:00)</label>
            <input id="expiresAt" name="expiresAt" type="datetime-local" step="1">
          </div>
          <div class="button-row">
            <c:choose>
              <c:when test="${empty invitationCode}"><button class="action-btn action-btn-primary" type="submit" name="action" value="GENERATE">Generate Code</button></c:when>
              <c:otherwise>
                <button class="action-btn action-btn-primary" type="submit" name="action" value="REPLACE" data-confirm="Replace the current invitation? The previous code will stop working.">Replace Code</button>
                <button class="action-btn action-btn-danger" type="submit" name="action" value="REVOKE" formnovalidate data-confirm="Revoke the current invitation?">Revoke Code</button>
              </c:otherwise>
            </c:choose>
          </div>
        </form>
      </c:otherwise>
    </c:choose>
    <a class="action-btn action-btn-secondary" style="margin-top:16px" href="${pageContext.request.contextPath}/courses/detail?courseId=${courseId}">Back to course</a>
  </div>
</section>
<%@ include file="../learning/end.jspf" %>

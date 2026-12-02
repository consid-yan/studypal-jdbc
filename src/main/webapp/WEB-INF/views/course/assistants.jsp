<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="course-heading.jspf" %>
<%@ include file="course-banner.jspf" %>
<section class="panel-grid">
  <div class="warm-card fade-in-d2">
    <h2>Eligible Students</h2>
    <p class="muted">Active students with no active enrollment or assistant appointment in this course.</p>
    <form class="filter-bar" method="get" action="${pageContext.request.contextPath}/courses/assistants" style="margin-top:16px">
      <input type="hidden" name="courseId" value="${courseId}">
      <div><label for="q">Student Name</label><input id="q" name="q" maxlength="100" value="<c:out value='${search}'/>"></div>
      <button class="action-btn action-btn-secondary" type="submit">Search</button>
    </form>
    <div class="table-like">
      <c:forEach items="${candidates.entries()}" var="candidate">
        <form class="soft-card user-row" method="post" action="${pageContext.request.contextPath}/courses/membership">
          <%@ include file="../fragments/csrf.jspf" %>
          <input type="hidden" name="courseId" value="${courseId}"><input type="hidden" name="studentId" value="${candidate.id().value()}">
          <div class="user-meta"><p class="strong-title"><c:out value="${candidate.fullName()}"/></p><span class="muted">Student account ${candidate.id().value()}</span></div>
          <button class="action-btn action-btn-primary" name="action" value="APPOINT" type="submit" data-confirm="Appoint this student as a teaching assistant?">Appoint Assistant</button>
        </form>
      </c:forEach>
      <c:if test="${empty candidates.entries()}"><p class="muted">No eligible students found.</p></c:if>
    </div>
    <div class="button-row" style="margin-top:16px">
      <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/courses/members?courseId=${courseId}&amp;group=ASSISTANTS">Back to assistants</a>
      <c:url var="firstCandidates" value="/courses/assistants"><c:param name="courseId" value="${courseId}"/><c:param name="q" value="${search}"/></c:url>
      <c:if test="${not empty after}"><a class="action-btn action-btn-secondary" href="<c:out value='${firstCandidates}'/>">First page</a></c:if>
      <c:if test="${not empty candidates.nextAfter()}">
        <c:url var="nextCandidates" value="/courses/assistants"><c:param name="courseId" value="${courseId}"/><c:param name="q" value="${search}"/><c:param name="after" value="${candidates.nextAfter()}"/></c:url>
        <a class="action-btn action-btn-secondary" href="<c:out value='${nextCandidates}'/>">Next page</a>
      </c:if>
    </div>
  </div>
</section>
<%@ include file="../learning/end.jspf" %>

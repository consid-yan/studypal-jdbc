<%@ page contentType="text/html;charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageHeading" value="My Profile"/>
<%@ include file="personal-start.jspf" %>
<%@ include file="../fragments/feedback.jspf" %>
<section class="panel-grid">
  <div class="warm-card fade-in">
    <h2>Contact Information</h2>
    <form class="form-stack" method="post" action="${pageContext.request.contextPath}/account/profile">
      <%@ include file="../fragments/csrf.jspf" %>
      <c:set var="formAccount" value="${profile}"/>
      <%@ include file="contact-fields.jspf" %>
      <button class="action-btn action-btn-primary" type="submit">Save profile</button>
    </form>
  </div>
  <aside class="warm-card fade-in-d1">
    <h2>Profile Summary</h2>
    <dl class="table-like">
      <div class="soft-card"><dt class="muted">Username</dt><dd class="strong-title"><c:out value="${profile.username}"/></dd></div>
      <div class="soft-card"><dt class="muted">Role and Status</dt><dd><span class="badge">${profile.role}</span> <span class="badge">${profile.status}</span></dd></div>
      <div class="soft-card"><dt class="muted">Account ID</dt><dd>${profile.id}</dd></div>
      <div class="soft-card"><dt class="muted">Created (UTC)</dt><dd><c:out value="${profile.createdAt}"/></dd></div>
      <c:choose>
        <c:when test="${profile.role eq 'STUDENT'}">
          <div class="soft-card"><dt class="muted">Student Number</dt><dd>${profile.businessNumber}</dd></div>
          <div class="soft-card"><dt class="muted">Major</dt><dd><c:out value="${majorName}"/></dd></div>
          <div class="soft-card"><dt class="muted">Degree and Year</dt><dd>${profile.degreeLevel} · ${profile.yearOfStudy}</dd></div>
          <c:if test="${not empty profile.className}"><div class="soft-card"><dt class="muted">Class</dt><dd><c:out value="${profile.className}"/></dd></div></c:if>
        </c:when>
        <c:otherwise>
          <div class="soft-card"><dt class="muted">${profile.role eq 'LECTURER' ? 'Employee Number' : 'Administrator Number'}</dt><dd>${profile.businessNumber}</dd></div>
          <div class="soft-card"><dt class="muted">Department</dt><dd><c:out value="${profile.department}"/></dd></div>
          <c:if test="${not empty profile.title}"><div class="soft-card"><dt class="muted">Academic Title</dt><dd><c:out value="${profile.title}"/></dd></div></c:if>
          <c:if test="${not empty profile.office}"><div class="soft-card"><dt class="muted">Office</dt><dd><c:out value="${profile.office}"/></dd></div></c:if>
          <c:if test="${not empty profile.position}"><div class="soft-card"><dt class="muted">Position</dt><dd><c:out value="${profile.position}"/></dd></div></c:if>
        </c:otherwise>
      </c:choose>
    </dl>
  </aside>
</section>
<%@ include file="personal-end.jspf" %>

<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>StudyPal</title>
<%@ include file="../fragments/workspace-head.jspf" %>
</head>
<body>
<main class="workspace-content"><div class="content-inner">
  <section class="warm-card state-warning fade-in">
    <span class="badge accent">${errorStatus eq 403 ? 'ACCESS DENIED' : 'ERROR'}</span>
    <h2 style="margin-top:14px"><c:out value="${errorMessage}"/></h2>
    <c:choose>
      <c:when test="${errorStatus eq 401}"><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/login">Sign In</a></c:when>
      <c:otherwise><a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/">Home</a></c:otherwise>
    </c:choose>
  </section>
</div></main>
</body>
</html>

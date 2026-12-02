<%@ page contentType="text/html;charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>StudyPal Major Management</title>
<%@ include file="../fragments/workspace-head.jspf" %>
</head>
<body>
<div class="workspace-shell">
  <%@ include file="../fragments/admin-sidebar.jspf" %>
  <div class="workspace-main">
    <header class="workspace-header"><div class="header-inner"><div><h1>Major Management</h1></div><div class="header-badges"><span class="pill">Active Admin</span></div></div></header>
    <main class="workspace-content"><div class="content-inner">
      <section class="hero-card fade-in"><p class="eyebrow">ACCOUNT CONTROL</p><h2>Manage the major directory.</h2></section>
      <%@ include file="../fragments/feedback.jspf" %>
      <section class="management-grid">
        <div class="warm-card fade-in-d2">
          <h2>Majors</h2>
          <div class="table-like">
            <c:forEach items="${majors}" var="major">
              <div class="soft-card">
                <form method="post" class="form-stack" action="${pageContext.request.contextPath}/admin/majors">
                  <%@ include file="../fragments/csrf.jspf" %>
                  <input type="hidden" name="majorId" value="${major.id().value()}">
                  <div><label for="major-${major.id().value()}">Major name · ID ${major.id().value()}</label>
                    <input id="major-${major.id().value()}" name="name" value="<c:out value='${major.name()}'/>" maxlength="100" required></div>
                  <div class="button-row">
                    <button type="submit" name="action" value="RENAME" class="action-btn action-btn-secondary">Rename</button>
                    <button type="submit" name="action" value="REMOVE" class="action-btn action-btn-danger" formnovalidate data-confirm="Delete this major?">Delete</button>
                  </div>
                </form>
              </div>
            </c:forEach>
            <c:if test="${empty majors}"><p class="muted">No majors found.</p></c:if>
          </div>
        </div>
        <aside class="warm-card fade-in-d3">
          <h2>Create Major</h2>
          <form class="form-stack" method="post" action="${pageContext.request.contextPath}/admin/majors">
            <%@ include file="../fragments/csrf.jspf" %>
            <input type="hidden" name="action" value="CREATE">
            <div><label for="new-major">Major Name</label><input id="new-major" name="name" maxlength="100" required></div>
            <button class="action-btn action-btn-primary" type="submit">Create Major</button>
          </form>
        </aside>
      </section>
    </div></main>
  </div>
</div>
<script src="${pageContext.request.contextPath}/assets/js/app.js"></script>
</body>
</html>

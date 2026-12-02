<%@ page contentType="text/html;charset=UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<c:set var="pageHeading" value="Change Password"/>
<%@ include file="personal-start.jspf" %>
<%@ include file="../fragments/feedback.jspf" %>
<section class="panel-grid">
  <div class="warm-card fade-in" style="max-width:660px">
    <h2>Account Password</h2>
    <form class="form-stack" method="post" action="${pageContext.request.contextPath}/account/password">
      <%@ include file="../fragments/csrf.jspf" %>
      <div><label for="currentPassword">Current Password</label>
        <input id="currentPassword" name="currentPassword" type="password" autocomplete="current-password" required></div>
      <div><label for="newPassword">New Password</label>
        <input id="newPassword" name="newPassword" type="password" autocomplete="new-password" required></div>
      <div><label for="confirmPassword">Confirm New Password</label>
        <input id="confirmPassword" name="confirmPassword" type="password" autocomplete="new-password" required></div>
      <button class="action-btn action-btn-primary" type="submit">Change password</button>
    </form>
  </div>
</section>
<%@ include file="personal-end.jspf" %>

<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<%@ include file="assignment-heading.jspf" %>
<section class="warm-card p-6 fade-in-d2">
  <h2 class="text-base font-bold text-textDark mb-2">Suggested Learning Steps</h2>
  <p class="text-sm text-textMuted mb-4">Select and edit the suggestions you want to add as private learning steps.</p>
  <form class="space-y-3" method="post" action="${pageContext.request.contextPath}/learning/plan/accept" data-loading-message="Adding selected steps&hellip;">
    <%@ include file="review-fields.jspf" %>
    <c:forEach items="${suggestions}" var="suggestion" varStatus="index">
      <fieldset class="task-card p-4 rounded-xl bg-cream border border-border/60 learning-form" style="min-width:0">
        <legend class="text-sm font-semibold">Suggestion ${index.count}</legend>
        <label class="inline-flex items-center gap-2 text-sm mb-3"><input type="checkbox" name="select${index.count}" value="true"> Add this step</label>
        <div class="form-stack">
          <div><label for="title${index.count}">Title</label><input id="title${index.count}" name="title${index.count}" class="w-full" value="<c:out value='${suggestion.title()}'/>"></div>
          <div><label for="description${index.count}">Description</label><textarea id="description${index.count}" name="description${index.count}" rows="3" class="w-full"><c:out value="${suggestion.description()}"/></textarea></div>
        </div>
      </fieldset>
    </c:forEach>
    <button class="action-btn action-btn-primary" type="submit">Add Selected Steps</button>
    <p class="text-xs text-textMuted mt-2" data-loading-status role="status"></p>
  </form>
  <form class="mt-3" method="post" action="${pageContext.request.contextPath}/learning/plan/cancel">
    <%@ include file="review-fields.jspf" %>
    <button class="action-btn action-btn-secondary" type="submit">Cancel Suggestions</button>
  </form>
</section>
<%@ include file="end.jspf" %>

<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ include file="../account/personal-start.jspf" %>
<%@ include file="assignment-heading.jspf" %>
<section class="warm-card p-6 fade-in-d2">
  <h2 class="text-base font-bold text-textDark mb-4">${empty editStep ? 'New Private Learning Step' : 'Private Learning Step'}</h2>
  <form class="form-stack learning-form" method="post" action="${pageContext.request.contextPath}/learning/steps/${empty editStep ? 'new' : 'edit'}">
    <%@ include file="../fragments/csrf.jspf" %>
    <input type="hidden" name="assignmentId" value="${assignmentLinkId}">
    <c:if test="${not empty editStep}"><input type="hidden" name="stepId" value="${editStep.id()}"></c:if>
    <div><label for="title">Title</label><input id="title" name="title" class="w-full" required value="<c:out value='${empty editStep ? null : editStep.title()}'/>"></div>
    <div><label for="description">Description</label><textarea id="description" name="description" class="w-full" rows="3"><c:out value="${empty editStep ? null : editStep.description()}"/></textarea></div>
    <div><label for="notes">Private Notes</label><textarea id="notes" name="notes" class="w-full" rows="3"><c:out value="${empty editStep ? null : editStep.notes()}"/></textarea></div>
    <fieldset class="grid gap-3"><legend class="text-sm font-semibold">Optional schedule (Asia/Singapore)</legend>
      <div class="flex gap-4 flex-wrap">
        <div><label for="start">Planned start</label><input type="datetime-local" step="any" id="start" name="start" value="<c:out value='${empty editStep ? null : editStep.startInput()}'/>"></div>
        <div><label for="end">Planned end</label><input type="datetime-local" step="any" id="end" name="end" value="<c:out value='${empty editStep ? null : editStep.endInput()}'/>"></div>
      </div>
    </fieldset>
    <div class="flex flex-wrap gap-3">
      <button class="action-btn action-btn-primary" type="submit">${empty editStep ? 'Add Learning Step' : 'Save Learning Step'}</button>
      <a class="action-btn action-btn-secondary" href="${pageContext.request.contextPath}/learning/detail?assignmentId=${assignmentLinkId}">Cancel</a>
    </div>
  </form>
</section>
<%@ include file="end.jspf" %>

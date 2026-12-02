package com.studypal.web.controller.account;

import com.studypal.application.access.Actor;
import com.studypal.application.account.AccountService;
import com.studypal.domain.id.UserId;
import com.studypal.domain.model.user.account.AccountStatus;
import com.studypal.domain.model.user.account.Role;
import com.studypal.domain.model.user.account.Username;
import com.studypal.domain.model.user.admin.AdminNumber;
import com.studypal.domain.model.user.lecturer.EmployeeNumber;
import com.studypal.domain.model.user.student.StudentNumber;
import com.studypal.error.StudyPalException;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.request.RequestParameters;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public final class AdminAccountsServlet extends HttpServlet {
    private static final String DASHBOARD = "/admin";
    private static final String DIRECTORY = "/admin/users";
    private static final String CREATE = DIRECTORY + "/new";
    private static final String EDIT = DIRECTORY + "/edit";
    private static final String STATUS = DIRECTORY + "/status";

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        var actor = WebViews.actor(request);
        var components = ApplicationComponents.from(getServletContext());
        var parameters = new RequestParameters(request);
        switch (request.getServletPath()) {
            case DASHBOARD -> {
                request.setAttribute("stats", components.analytics().administration(actor));
                request.setAttribute("activePage", "dashboard");
                WebViews.render(request, response, "account/admin-home");
            }
            case STATUS -> WebViews.postOnly(response);
            case CREATE -> showDirectory(request, response, actor,
                    parameters.optionalEnum("newRole", Role.class).orElse(Role.LECTURER), null);
            case EDIT -> showDirectory(request, response, actor, null, parameters.requiredId("userId", UserId::new));
            default -> showDirectory(request, response, actor, null, null);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        WebViews.bodyOnly(request);
        var actor = WebViews.actor(request);
        var parameters = new RequestParameters(request);
        switch (request.getServletPath()) {
            case CREATE -> create(request, response, actor, parameters);
            case EDIT -> edit(request, response, actor, parameters);
            case STATUS -> changeStatus(request, response, actor, parameters);
            default -> {
                response.setHeader("Allow", "GET, HEAD, OPTIONS");
                response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            }
        }
    }

    private void create(HttpServletRequest request, HttpServletResponse response, Actor actor,
                        RequestParameters parameters) throws ServletException, IOException {
        var accountService = ApplicationComponents.from(getServletContext()).accounts();
        Role role = Role.LECTURER;
        try {
            role = parameters.requiredEnum("newRole", Role.class);
            AccountForms.validateCreationFields(parameters, role);
            var name = new Username(parameters.requiredString("username"));
            var details = AccountForms.contact(parameters);
            var password = parameters.requiredString("password");
            switch (role) {
                case STUDENT -> {
                    var profile = AccountForms.student(parameters);
                    accountService.createStudent(actor, name, details, password, new AccountService.StudentDetails(
                            parameters.requiredId("studentNo", StudentNumber::new), profile.major(), profile.degree(),
                            profile.year(), profile.className()));
                }
                case LECTURER -> {
                    var profile = AccountForms.lecturer(parameters);
                    accountService.createLecturer(actor, name, details, password, new AccountService.LecturerDetails(
                            parameters.requiredId("employeeNo", EmployeeNumber::new), profile.department(),
                            profile.title(), profile.office()));
                }
                case ADMIN -> {
                    var profile = AccountForms.administrator(parameters);
                    accountService.createAdministrator(actor, name, details, password,
                            new AccountService.AdministratorDetails(parameters.requiredId("adminNo", AdminNumber::new),
                                    profile.department(), profile.position()));
                }
            }
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure,
                    "A username, email, or institutional number is already in use, or the selected major changed.",
                    "The selected major no longer exists. Choose another major.");
            showDirectory(request, response, actor, role, null);
            return;
        }
        WebViews.redirectSaved(request, response, DIRECTORY);
    }

    private void edit(HttpServletRequest request, HttpServletResponse response, Actor actor,
                      RequestParameters parameters) throws ServletException, IOException {
        var components = ApplicationComponents.from(getServletContext());
        var id = parameters.requiredId("userId", UserId::new);
        var role = components.accountDirectory().account(actor, id).profile().identity().role();
        try {
            var details = AccountForms.contact(parameters);
            switch (role) {
                case STUDENT -> components.accounts().updateStudentProfile(actor, id, details,
                        AccountForms.student(parameters));
                case LECTURER -> components.accounts().updateLecturerProfile(actor, id, details,
                        AccountForms.lecturer(parameters));
                case ADMIN -> components.accounts().updateAdministratorProfile(actor, id, details,
                        AccountForms.administrator(parameters));
            }
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure,
                    "That email is already used or the selected major changed.",
                    "The selected major no longer exists. Choose another major.");
            showDirectory(request, response, actor, null, id);
            return;
        }
        WebViews.redirectSaved(request, response, EDIT + "?userId=" + id.value() + "#edit-account");
    }

    private void changeStatus(HttpServletRequest request, HttpServletResponse response, Actor actor,
                              RequestParameters parameters) throws ServletException, IOException {
        var id = parameters.requiredId("userId", UserId::new);
        var enable = parameters.requiredBoolean("enabled");
        var accounts = ApplicationComponents.from(getServletContext()).accounts();
        try {
            if (enable) {
                accounts.enable(actor, id);
            } else {
                accounts.disable(actor, id);
            }
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure, enable
                    ? "The account was already enabled or its status has changed."
                    : "The account is already disabled, must remain active for administrator continuity, "
                            + "or is still responsible for an active course.", null);
            showDirectory(request, response, actor, null, id);
            return;
        }
        WebViews.redirectSaved(request, response, EDIT + "?userId=" + id.value() + "#edit-account");
    }

    private void showDirectory(HttpServletRequest request, HttpServletResponse response, Actor actor,
                               Role newRole, UserId edit) throws ServletException, IOException {
        var components = ApplicationComponents.from(getServletContext());
        var parameters = new RequestParameters(request);
        boolean listing = DIRECTORY.equals(request.getServletPath());
        var keyword = listing ? parameters.optionalString("keyword").orElse(null) : null;
        var role = listing ? parameters.optionalEnum("roleFilter", Role.class).orElse(null) : null;
        var status = listing ? parameters.optionalEnum("statusFilter", AccountStatus.class).orElse(null) : null;
        var after = listing ? parameters.optionalId("after", UserId::new).orElse(null) : null;
        var page = components.accountDirectory().accounts(actor, role, status, keyword, after);
        request.setAttribute("stats", components.analytics().administration(actor));
        request.setAttribute("entries", page.entries());
        request.setAttribute("nextAfter", page.nextAfter().map(UserId::value).orElse(null));
        request.setAttribute("after", after);
        request.setAttribute("keyword", keyword);
        request.setAttribute("roleFilter", role == null ? "" : role.name());
        request.setAttribute("statusFilter", status == null ? "" : status.name());
        request.setAttribute("roles", Role.values());
        request.setAttribute("statuses", AccountStatus.values());
        request.setAttribute("activePage", "users");
        request.setAttribute("viewerId", actor.userId().value());
        if (newRole != null || edit != null) {
            request.setAttribute("majors", components.majors().list(actor));
            AccountForms.choices(request);
        }
        if (edit != null) {
            request.setAttribute("managed", AccountForms.profile(components.accountDirectory().account(actor, edit)));
        }
        request.setAttribute("newRole", newRole == null ? null : newRole.name());
        WebViews.render(request, response, "account/admin-users");
    }
}

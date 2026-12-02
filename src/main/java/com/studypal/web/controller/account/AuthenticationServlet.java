package com.studypal.web.controller.account;

import com.studypal.application.account.AuthenticationService.SessionIdentity;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.domain.model.user.account.Role;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.error.RequestException;
import com.studypal.web.filter.CsrfFilter;
import com.studypal.web.request.RequestParameters;
import com.studypal.web.session.WebSessions;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Set;

public final class AuthenticationServlet extends HttpServlet {
    private static final Set<String> PERSONAL = Set.of("/account/profile", "/account/password", "/courses");
    private static final Set<String> STUDENT = Set.of("/student", "/student/progress", "/learning");
    private static final Set<String> ADMIN = Set.of("/admin", "/admin/users", "/admin/majors");
    private static final String LECTURER = "/lecturer";
    private static final Set<String> LOGIN_FIELDS = Set.of(CsrfFilter.PARAMETER, "identifier", "password", "returnTo");
    private final LoginAttempts attempts = new LoginAttempts(System::nanoTime);

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        if ("/logout".equals(request.getServletPath())) {
            WebViews.postOnly(response);
            return;
        }
        var parameters = new RequestParameters(request);
        prepareDestination(request, parameters);
        WebViews.render(request, response, "account/login");
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        WebViews.bodyOnly(request);
        if ("/logout".equals(request.getServletPath())) {
            WebViews.actor(request);
            WebSessions.invalidate(request.getSession(false));
            WebViews.redirect(request, response, "/");
            return;
        }

        var parameters = new RequestParameters(request);
        String returnTo = null;
        try {
            parameters.requireOnly(LOGIN_FIELDS);
            returnTo = prepareDestination(request, parameters);
            String identifier = parameters.requiredString("identifier");
            String password = parameters.requiredString("password");
            if (!attempts.tryStart(request.getRemoteAddr())) {
                response.setHeader("Retry-After", Integer.toString(LoginAttempts.RETRY_SECONDS));
                WebViews.message(request, response, 429, "Too many sign-in attempts. Please try again shortly.");
                WebViews.render(request, response, "account/login");
                return;
            }

            SessionIdentity identity;
            try {
                identity = ApplicationComponents.from(getServletContext()).authentication()
                        .authenticateSession(identifier, password);
            } finally {
                attempts.finished();
            }
            if (!WebSessions.establish(request, identity, (String) request.getAttribute(CsrfFilter.VIEW_ATTRIBUTE))) {
                WebViews.message(request, response, 403, "This sign-in form expired. Open a new sign-in page.");
                request.removeAttribute(CsrfFilter.VIEW_ATTRIBUTE);
                WebViews.render(request, response, "account/login");
                return;
            }
            WebViews.redirect(request, response, destination(identity.identity().role(), returnTo));
            return;
        } catch (RequestException failure) {
            WebViews.formError(request, response, failure, null, null);
        } catch (ApplicationException failure) {
            if (failure.code() != ApplicationErrorCode.INVALID_CREDENTIALS) {
                throw failure;
            }
            WebViews.message(request, response, 401, "Invalid username, email, or password.");
        }
        WebViews.render(request, response, "account/login");
    }

    private static String prepareDestination(HttpServletRequest request, RequestParameters parameters) {
        String target = parameters.optionalString("returnTo")
                .filter(path -> PERSONAL.contains(path) || ADMIN.contains(path) || STUDENT.contains(path)
                        || LECTURER.equals(path)).orElse(null);
        request.setAttribute("returnTo", target);
        return target;
    }

    private static String destination(Role role, String target) {
        boolean admin = role == Role.ADMIN;
        if (target != null && (PERSONAL.contains(target) || admin && ADMIN.contains(target)
                || role == Role.STUDENT && STUDENT.contains(target)
                || role == Role.LECTURER && LECTURER.equals(target))) {
            return target;
        }
        return switch (role) {
            case ADMIN -> "/admin";
            case LECTURER -> LECTURER;
            case STUDENT -> "/account/profile";
        };
    }
}

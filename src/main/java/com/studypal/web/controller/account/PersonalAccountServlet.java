package com.studypal.web.controller.account;

import com.studypal.application.access.Actor;
import com.studypal.application.account.query.AccountDirectoryQueries.Detail;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.error.StudyPalException;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.controller.WebViews;
import com.studypal.web.request.RequestParameters;
import com.studypal.web.session.WebSessions;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public final class PersonalAccountServlet extends HttpServlet {
    private static final String PROFILE = "/account/profile";
    private static final String PASSWORD = "/account/password";

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        render(request, response, WebViews.actor(request));
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        WebViews.bodyOnly(request);
        var actor = WebViews.actor(request);
        var parameters = new RequestParameters(request);
        var accounts = ApplicationComponents.from(getServletContext()).accounts();
        try {
            if (PROFILE.equals(request.getServletPath())) {
                accounts.updateProfile(actor, AccountForms.contact(parameters));
            } else {
                String current = parameters.requiredString("currentPassword");
                String password = parameters.requiredString("newPassword");
                if (!password.equals(parameters.requiredString("confirmPassword"))) {
                    WebViews.message(request, response, 400, "The new passwords do not match.");
                    render(request, response, actor);
                    return;
                }
                accounts.changePassword(actor, current, password);
                WebSessions.invalidate(request.getSession(false));
                WebViews.redirect(request, response, "/login");
                return;
            }
        } catch (ApplicationException failure) {
            switch (failure.code()) {
                case INVALID_CREDENTIALS -> WebViews.message(request, response, 401,
                        "The current password was not accepted.");
                case DUPLICATE_RESOURCE -> WebViews.message(request, response, 409,
                        "That email is already used as an email or username.");
                case CONFLICT -> WebViews.message(request, response, 409,
                        "Your password changed while this form was open. Try again with the current password.");
                default -> throw failure;
            }
            render(request, response, actor);
            return;
        } catch (StudyPalException failure) {
            WebViews.formError(request, response, failure, null, null);
            render(request, response, actor);
            return;
        }
        WebViews.redirectSaved(request, response, request.getServletPath());
    }

    private void render(HttpServletRequest request, HttpServletResponse response, Actor actor)
            throws ServletException, IOException {
        var components = ApplicationComponents.from(getServletContext());
        var accounts = components.accounts();
        var profile = accounts.profile(actor);
        request.setAttribute("viewerRole", profile.identity().role().name());
        if (PROFILE.equals(request.getServletPath())) {
            var detail = switch (profile.identity().role()) {
                case STUDENT -> new Detail(profile, accounts.studentProfile(actor), null, null);
                case LECTURER -> new Detail(profile, null, accounts.lecturerProfile(actor), null);
                case ADMIN -> new Detail(profile, null, null, accounts.administratorProfile(actor));
            };
            if (detail.student() != null) {
                request.setAttribute("majorName", components.majors().get(actor, detail.student().majorId()).name());
            }
            request.setAttribute("profile", AccountForms.profile(detail));
            request.setAttribute("activePage", "profile");
            WebViews.render(request, response, "account/profile");
        } else {
            request.setAttribute("activePage", "password");
            WebViews.render(request, response, "account/password");
        }
    }
}

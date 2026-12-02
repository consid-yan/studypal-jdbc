package com.studypal.web.controller;

import com.studypal.application.access.Actor;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.error.StudyPalException;
import com.studypal.web.error.ErrorMapper;
import com.studypal.web.error.RequestErrorCode;
import com.studypal.web.error.RequestException;
import com.studypal.web.filter.AuthenticationFilter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public final class WebViews {
    private static final String SAVED_DESTINATION = WebViews.class.getName() + ".savedDestination";

    private WebViews() { }

    public static Actor actor(HttpServletRequest request) {
        if (request.getAttribute(AuthenticationFilter.ACTOR_ATTRIBUTE) instanceof Actor actor) {
            return actor;
        }
        throw new ApplicationException(ApplicationErrorCode.UNAUTHENTICATED, "Authentication is required.");
    }

    public static void render(HttpServletRequest request, HttpServletResponse response, String view)
            throws ServletException, IOException {
        if ("GET".equals(request.getMethod()) && response.getStatus() == HttpServletResponse.SC_OK) {
            var session = request.getSession(false);
            if (session != null) {
                String query = request.getQueryString();
                String destination = request.getServletPath() + (query == null ? "" : "?" + query);
                synchronized (session) {
                    try {
                        if (destination.equals(session.getAttribute(SAVED_DESTINATION))) {
                            session.removeAttribute(SAVED_DESTINATION);
                            request.setAttribute("saved", true);
                        }
                    } catch (IllegalStateException invalidated) {
                        // A concurrent sign-out already cleared the notification.
                    }
                }
            }
        }
        request.getRequestDispatcher("/WEB-INF/views/" + view + ".jsp").forward(request, response);
    }

    public static void redirect(HttpServletRequest request, HttpServletResponse response, String path) {
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", request.getContextPath() + path);
    }

    public static void redirectSaved(HttpServletRequest request, HttpServletResponse response, String path) {
        int anchor = path.indexOf('#');
        String destination = anchor < 0 ? path : path.substring(0, anchor);
        String fragment = anchor < 0 ? "" : path.substring(anchor);
        destination += destination.contains("?") ? "&saved=true" : "?saved=true";
        var session = request.getSession(false);
        if (session != null) {
            synchronized (session) {
                try {
                    session.setAttribute(SAVED_DESTINATION, destination);
                } catch (IllegalStateException invalidated) {
                    // A concurrent sign-out cannot undo an operation that has committed.
                }
            }
        }
        redirect(request, response, destination + fragment);
    }

    public static void postOnly(HttpServletResponse response) {
        response.setHeader("Allow", "POST, OPTIONS");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    public static void bodyOnly(HttpServletRequest request) {
        if (request.getQueryString() != null) {
            throw new RequestException(RequestErrorCode.INVALID_PARAMETER, "Submit the form fields in the body.");
        }
    }

    public static void formError(HttpServletRequest request, HttpServletResponse response,
                                 StudyPalException failure, String conflictMessage, String missingMessage) {
        int status = ErrorMapper.status(failure);
        String message = switch (status) {
            case 400 -> "Check the required fields and their formats.";
            case 409 -> conflictMessage;
            case 404 -> missingMessage;
            default -> null;
        };
        if (message == null) {
            throw failure;
        }
        message(request, response, status, message);
    }

    public static void message(HttpServletRequest request, HttpServletResponse response, int status, String text) {
        response.setStatus(status);
        request.setAttribute("formError", text);
    }
}

package com.studypal.web.filter;

import com.studypal.application.access.Actor;
import com.studypal.application.account.AuthenticationService;
import com.studypal.application.error.ApplicationErrorCode;
import com.studypal.application.error.ApplicationException;
import com.studypal.web.bootstrap.ApplicationComponents;
import com.studypal.web.error.RequestErrorCode;
import com.studypal.web.error.RequestException;
import com.studypal.web.session.WebSessions;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

public final class AuthenticationFilter extends HttpFilter {
    public static final String ACTOR_ATTRIBUTE = Actor.class.getName();
    static final String LOGIN_PATH = "/login";

    private static final Set<String> PUBLIC_ASSETS = Set.of(
            "/assets/css/style.css", "/assets/css/workspace.css", "/assets/js/app.js");
    private transient AuthenticationService authentication;

    @Override
    public void init(FilterConfig config) {
        authentication = ApplicationComponents.from(config.getServletContext()).authentication();
    }

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String path = request.getServletPath();
        boolean read = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
        boolean landing = path.isEmpty() || "/".equals(path) || "/index.jsp".equals(path);
        boolean login = LOGIN_PATH.equals(path);
        boolean asset = isPublicAsset(request);
        if (request.getPathInfo() == null
                && (read && (landing || asset) || login && (read || "POST".equals(request.getMethod())))) {
            chain.doFilter(request, response);
            return;
        }
        String lowerPath = path.toLowerCase(Locale.ROOT);
        if (lowerPath.contains(".jsp") || login || landing || PUBLIC_ASSETS.contains(path)
                || "/register".equals(path) || "/admin/users/reset-password".equals(path)) {
            throw new RequestException(RequestErrorCode.ROUTE_NOT_FOUND, "The requested route is unavailable.");
        }

        var session = request.getSession(false);
        var authenticated = WebSessions.current(request, session).orElseThrow(() ->
                new ApplicationException(ApplicationErrorCode.UNAUTHENTICATED, "Authentication is required."));
        Actor actor;
        try {
            actor = authentication.revalidateSession(authenticated.userId(), authenticated.credentialVersion());
        } catch (ApplicationException failure) {
            if (failure.code() == ApplicationErrorCode.ACCOUNT_DISABLED
                    || failure.code() == ApplicationErrorCode.UNAUTHENTICATED) {
                WebSessions.invalidate(session);
            }
            throw failure;
        }
        request.setAttribute(ACTOR_ATTRIBUTE, actor);
        chain.doFilter(request, response);
    }

    static boolean isPublicAsset(HttpServletRequest request) {
        return request.getPathInfo() == null && PUBLIC_ASSETS.contains(request.getServletPath());
    }
}

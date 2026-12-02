package com.studypal.web.filter;

import com.studypal.web.error.RequestErrorCode;
import com.studypal.web.error.RequestException;
import com.studypal.web.request.RequestParameters;
import com.studypal.web.session.WebSessions;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

public final class CsrfFilter extends HttpFilter {
    public static final String PARAMETER = "_csrf";
    public static final String VIEW_ATTRIBUTE = "csrfToken";
    private final SecureRandom random = new SecureRandom();

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        boolean login = AuthenticationFilter.LOGIN_PATH.equals(request.getServletPath());
        boolean authenticated = request.getAttribute(AuthenticationFilter.ACTOR_ATTRIBUTE) != null;
        rejectQueryToken(request.getQueryString());

        if ("GET".equals(request.getMethod())) {
            if (login || authenticated) {
                request.setAttribute(VIEW_ATTRIBUTE, getOrCreateToken(request.getSession(login)));
            }
        } else if (!"HEAD".equals(request.getMethod()) && !"OPTIONS".equals(request.getMethod())) {
            String expected = existingToken(request.getSession(false));
            String[] submitted = RequestParameters.parameterValues(request, PARAMETER);
            if (expected == null || submitted == null || submitted.length != 1
                    || submitted[0].length() != expected.length()
                    || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                    submitted[0].getBytes(StandardCharsets.US_ASCII))) {
                throw new RequestException(RequestErrorCode.CSRF_REJECTED, "The form token is invalid.");
            }
            request.setAttribute(VIEW_ATTRIBUTE, expected);
        }
        chain.doFilter(request, response);
    }

    private static void rejectQueryToken(String query) {
        if (query == null) {
            return;
        }
        try {
            for (String parameter : query.split("&")) {
                int separator = parameter.indexOf('=');
                String name = separator < 0 ? parameter : parameter.substring(0, separator);
                if (PARAMETER.equals(URLDecoder.decode(name, StandardCharsets.UTF_8))) {
                    throw new RequestException(RequestErrorCode.CSRF_REJECTED, "The form token must be in the body.");
                }
            }
        } catch (IllegalArgumentException malformedQuery) {
            throw new RequestException(RequestErrorCode.MALFORMED_REQUEST, "The query string is malformed.");
        }
    }

    private String getOrCreateToken(HttpSession session) {
        if (session == null) {
            return null;
        }
        synchronized (session) {
            String token = existingToken(session);
            if (token == null) {
                byte[] bytes = new byte[32];
                random.nextBytes(bytes);
                token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
                session.setAttribute(WebSessions.CSRF_TOKEN, token);
            }
            return token;
        }
    }

    private static String existingToken(HttpSession session) {
        if (session != null) {
            try {
                if (session.getAttribute(WebSessions.CSRF_TOKEN) instanceof String token) {
                    return token;
                }
            } catch (IllegalStateException invalidated) {
                return null;
            }
        }
        return null;
    }
}

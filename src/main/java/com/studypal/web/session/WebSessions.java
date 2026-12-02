package com.studypal.web.session;

import com.studypal.application.account.AuthenticationService.SessionIdentity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.util.Optional;

public final class WebSessions {
    private static final String AUTHENTICATED = AuthenticatedSession.class.getName();
    public static final String CSRF_TOKEN = WebSessions.class.getName() + ".csrfToken";

    private WebSessions() { }

    public static Optional<AuthenticatedSession> current(HttpServletRequest request, HttpSession session) {
        if (session == null || !request.isRequestedSessionIdFromCookie()) {
            return Optional.empty();
        }
        synchronized (session) {
            try {
                if (session.getId().equals(request.getRequestedSessionId())
                        && session.getAttribute(AUTHENTICATED) instanceof AuthenticatedSession identity) {
                    return Optional.of(identity);
                }
            } catch (IllegalStateException invalidated) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /** Rotate only the session that supplied the validated form token. */
    public static boolean establish(HttpServletRequest request, SessionIdentity identity, String validatedToken) {
        HttpSession session = request.getSession(false);
        if (session == null || validatedToken == null || !request.isRequestedSessionIdFromCookie()) {
            return false;
        }
        synchronized (session) {
            try {
                if (!session.getId().equals(request.getRequestedSessionId())
                        || !validatedToken.equals(session.getAttribute(CSRF_TOKEN))) {
                    return false;
                }
                request.changeSessionId();
                session.removeAttribute(CSRF_TOKEN);
                session.setAttribute(AUTHENTICATED,
                        new AuthenticatedSession(identity.identity().userId(), identity.credentialVersion()));
                return true;
            } catch (IllegalStateException invalidated) {
                return false;
            }
        }
    }

    /** Invalidate the exact session observed by the caller, including its CSRF token. */
    public static void invalidate(HttpSession session) {
        if (session != null) {
            synchronized (session) {
                try {
                    session.invalidate();
                } catch (IllegalStateException alreadyInvalidated) {
                    // A concurrent request already invalidated the session.
                }
            }
        }
    }
}

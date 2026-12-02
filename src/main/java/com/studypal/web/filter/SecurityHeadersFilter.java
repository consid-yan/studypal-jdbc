package com.studypal.web.filter;

import com.studypal.web.error.RequestErrorCode;
import com.studypal.web.error.RequestException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public final class SecurityHeadersFilter extends HttpFilter {
    // The existing inline CSS, SVG textures, handlers, fonts, and CDN scripts are audited in WEB_MIGRATION.md.
    private static final String CSP = "default-src 'self'; base-uri 'none'; object-src 'none'; "
            + "frame-ancestors 'none'; form-action 'self'; "
            + "script-src 'self' 'unsafe-inline' https://cdn.tailwindcss.com "
            + "https://cdn.jsdelivr.net/npm/flatpickr@4.6.13/dist/flatpickr.min.js; "
            + "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com "
            + "https://cdn.jsdelivr.net/npm/flatpickr@4.6.13/dist/flatpickr.min.css; "
            + "font-src 'self' https://fonts.gstatic.com; img-src 'self' data:";

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        apply(response, !AuthenticationFilter.isPublicAsset(request));
        if (!request.isSecure() && !allowsLocalHttp(request)) {
            throw new RequestException(RequestErrorCode.HTTPS_REQUIRED, "This route requires HTTPS.");
        }
        chain.doFilter(request, response);
    }

    static void apply(HttpServletResponse response, boolean sensitive) {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("Content-Security-Policy", CSP);
        if (sensitive) {
            response.setHeader("Cache-Control", "no-store");
        }
    }

    private static boolean isLoopback(String address) {
        return "127.0.0.1".equals(address) || "::1".equals(address) || "0:0:0:0:0:0:0:1".equals(address);
    }

    private static boolean allowsLocalHttp(HttpServletRequest request) {
        String host = request.getServerName();
        return !request.getServletContext().getSessionCookieConfig().isSecure()
                && isLoopback(request.getRemoteAddr()) && isLoopback(request.getLocalAddr())
                && ("localhost".equalsIgnoreCase(host) || isLoopback(host) || "[::1]".equals(host));
    }
}

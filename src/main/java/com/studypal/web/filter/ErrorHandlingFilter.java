package com.studypal.web.filter;

import com.studypal.web.error.ErrorMapper;
import com.studypal.web.controller.WebViews;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public final class ErrorHandlingFilter extends HttpFilter {
    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        try {
            chain.doFilter(request, response);
        } catch (ServletException | IOException | RuntimeException failure) {
            int status = ErrorMapper.status(failure);
            boolean committed = response.isCommitted();
            if (status >= 500 || committed) {
                request.getServletContext().log("StudyPal request failed, HTTP " + status
                        + (committed ? " after response commit. " : ". ") + ErrorMapper.diagnostic(failure));
            }
            if (!committed) {
                response.reset();
                SecurityHeadersFilter.apply(response, true);
                response.setStatus(status);
                response.addHeader("Vary", "Accept");
                String accept = request.getHeader("Accept");
                if (accept != null && accept.contains("text/html")) {
                    response.setContentType("text/html;charset=UTF-8");
                    if (!"HEAD".equals(request.getMethod())) {
                        request.setAttribute("errorStatus", status);
                        request.setAttribute("errorMessage", ErrorMapper.publicMessage(status));
                        WebViews.render(request, response, "error/request");
                    }
                    return;
                }
                response.setContentType("text/plain;charset=UTF-8");
                if (!"HEAD".equals(request.getMethod())) {
                    response.getWriter().println(ErrorMapper.publicMessage(status));
                }
            }
        }
    }
}

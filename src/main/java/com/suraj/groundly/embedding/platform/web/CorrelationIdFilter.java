package com.suraj.groundly.embedding.platform.web;

import com.suraj.groundly.embedding.platform.PlatformConstants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gives every request a correlation id, taken from the caller when it is well formed, and puts it
 * in the log context and the response.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String correlationId = resolve(request.getHeader(PlatformConstants.CORRELATION_ID_HEADER));
        MDC.put(PlatformConstants.MDC_CORRELATION_ID, correlationId);
        response.setHeader(PlatformConstants.CORRELATION_ID_HEADER, correlationId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(PlatformConstants.MDC_CORRELATION_ID);
            MDC.remove(PlatformConstants.MDC_USER_ID);
        }
    }

    /** Returns the caller's id when it is safe to log, otherwise a new one. */
    static String resolve(String header) {
        return header != null && SAFE_ID.matcher(header).matches()
                ? header
                : UUID.randomUUID().toString();
    }
}

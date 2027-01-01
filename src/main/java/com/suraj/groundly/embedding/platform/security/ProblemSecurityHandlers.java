package com.suraj.groundly.embedding.platform.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.platform.error.ApiErrorCode;
import com.suraj.groundly.embedding.platform.error.CommonErrorCode;
import com.suraj.groundly.embedding.platform.error.ProblemDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/** Answers 401 and 403 from the security filters with the same problem body as the API. */
@Component
public class ProblemSecurityHandlers {

    private static final String BEARER_CHALLENGE = "Bearer";

    private final ObjectMapper objectMapper;

    public ProblemSecurityHandlers(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public AuthenticationEntryPoint entryPoint() {
        return (request, response, exception) -> {
            response.setHeader("WWW-Authenticate", BEARER_CHALLENGE);
            write(request, response, CommonErrorCode.UNAUTHORIZED);
        };
    }

    public AccessDeniedHandler accessDeniedHandler() {
        return (request, response, exception) ->
                write(request, response, CommonErrorCode.FORBIDDEN);
    }

    private void write(HttpServletRequest request, HttpServletResponse response, ApiErrorCode code)
            throws IOException {
        ProblemDetail problem = ProblemDetails.of(code, code.title(), request.getRequestURI());
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}

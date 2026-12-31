package com.suraj.rag.embedding.platform.error;

import com.suraj.rag.embedding.platform.PlatformConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every error into an RFC 7807 problem response with a stable {@code code}, the correlation
 * id and the time. Client errors are logged as warnings without a stack trace, server errors as
 * errors with one. Messages of unexpected errors never reach the caller.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String FIELD = "field";
    private static final String MESSAGE = "message";

    @ExceptionHandler(ApplicationException.class)
    ResponseEntity<ProblemDetail> handleApplication(
            ApplicationException exception, HttpServletRequest request) {
        ApiErrorCode code = exception.errorCode();
        if (code.status().is5xxServerError()) {
            log.error(
                    "Request failed: code={} path={}",
                    code.name(),
                    request.getRequestURI(),
                    exception);
        } else {
            log.warn(
                    "Request rejected: code={} path={} reason={}",
                    code.name(),
                    request.getRequestURI(),
                    exception.getMessage());
        }
        return respond(ProblemDetails.of(code, exception.getMessage(), request.getRequestURI()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException exception, HttpServletRequest request) {
        List<Map<String, String>> errors =
                exception.getConstraintViolations().stream()
                        .map(
                                violation ->
                                        Map.of(
                                                FIELD,
                                                String.valueOf(violation.getPropertyPath()),
                                                MESSAGE,
                                                violation.getMessage()))
                        .toList();
        ProblemDetail problem =
                ProblemDetails.of(
                        CommonErrorCode.VALIDATION_FAILED,
                        CommonErrorCode.VALIDATION_FAILED.title(),
                        request.getRequestURI());
        problem.setProperty(PlatformConstants.PROBLEM_ERRORS, errors);
        return respond(problem);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> handleAccessDenied(HttpServletRequest request) {
        return respond(
                ProblemDetails.of(
                        CommonErrorCode.FORBIDDEN,
                        CommonErrorCode.FORBIDDEN.title(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> handleAuthentication(HttpServletRequest request) {
        return respond(
                ProblemDetails.of(
                        CommonErrorCode.UNAUTHORIZED,
                        CommonErrorCode.UNAUTHORIZED.title(),
                        request.getRequestURI()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(
            Exception exception, HttpServletRequest request) {
        log.error("Unexpected failure: path={}", request.getRequestURI(), exception);
        return respond(
                ProblemDetails.of(
                        CommonErrorCode.INTERNAL_ERROR,
                        CommonErrorCode.INTERNAL_ERROR.title(),
                        request.getRequestURI()));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        List<Map<String, String>> errors =
                exception.getBindingResult().getFieldErrors().stream()
                        .map(GlobalExceptionHandler::toError)
                        .toList();
        ProblemDetail problem = exception.getBody();
        problem.setDetail(
                errors.isEmpty()
                        ? CommonErrorCode.VALIDATION_FAILED.title()
                        : errors.getFirst().get(FIELD) + " " + errors.getFirst().get(MESSAGE));
        problem.setProperty(PlatformConstants.PROBLEM_ERRORS, errors);
        return handleExceptionInternal(exception, problem, headers, status, request);
    }

    /** Adds the shared fields to the problems Spring MVC builds for its own errors. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            @Nullable Object body,
            HttpHeaders headers,
            HttpStatusCode statusCode,
            WebRequest request) {
        if (body instanceof ProblemDetail problem) {
            String code =
                    statusCode.value() == CommonErrorCode.VALIDATION_FAILED.status().value()
                            ? CommonErrorCode.VALIDATION_FAILED.name()
                            : ProblemDetails.codeFor(statusCode);
            ProblemDetails.enrich(problem, code, pathOf(request));
            log.warn(
                    "Request rejected: code={} path={} reason={}",
                    code,
                    pathOf(request),
                    problem.getDetail());
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    private static Map<String, String> toError(FieldError error) {
        return Map.of(FIELD, error.getField(), MESSAGE, String.valueOf(error.getDefaultMessage()));
    }

    private static String pathOf(WebRequest request) {
        return request instanceof ServletWebRequest servlet
                ? servlet.getRequest().getRequestURI()
                : null;
    }

    private static ResponseEntity<ProblemDetail> respond(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus()).body(problem);
    }
}

package com.suraj.groundly.embedding.platform.resilience;

import com.suraj.groundly.embedding.platform.error.CommonErrorCode;
import com.suraj.groundly.embedding.platform.error.ProblemDetails;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Answers 503 when a circuit breaker is open, so callers know to try again later. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ResilienceExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ResilienceExceptionHandler.class);
    private static final String RETRY_AFTER = "Retry-After";
    private static final String RETRY_AFTER_SECONDS = "30";

    @ExceptionHandler(CallNotPermittedException.class)
    public ResponseEntity<ProblemDetail> handleOpenCircuit(
            CallNotPermittedException exception, HttpServletRequest request) {
        String breaker = exception.getCausingCircuitBreakerName();
        log.warn("Call rejected, circuit breaker {} is open", breaker);
        ProblemDetail problem =
                ProblemDetails.of(
                        CommonErrorCode.DEPENDENCY_UNAVAILABLE,
                        "A service this request depends on is unavailable. Try again shortly.",
                        request.getRequestURI());
        return ResponseEntity.status(problem.getStatus())
                .header(RETRY_AFTER, RETRY_AFTER_SECONDS)
                .body(problem);
    }
}

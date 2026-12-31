package com.suraj.rag.embedding.platform.aop;

import com.suraj.rag.embedding.platform.config.PlatformProperties;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Times controllers, services and classes marked {@link Monitored}, logs slow calls and failures,
 * and records a timer per method. Arguments and return values are never logged, so tokens, file
 * contents and personal data stay out of the logs.
 */
@Aspect
@Component
@ConditionalOnProperty(
        prefix = "platform.logging",
        name = "aspect-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class LoggingAspect {

    static final String TIMER_NAME = "rag.method.calls";
    private static final String TAG_CLASS = "class";
    private static final String TAG_METHOD = "method";
    private static final String TAG_OUTCOME = "outcome";
    private static final String SUCCESS = "success";
    private static final String FAILURE = "failure";
    private static final Logger log = LoggerFactory.getLogger(LoggingAspect.class);

    private final MeterRegistry meterRegistry;
    private final Duration slowThreshold;

    public LoggingAspect(MeterRegistry meterRegistry, PlatformProperties properties) {
        this.meterRegistry = meterRegistry;
        this.slowThreshold = properties.logging().slowThreshold();
    }

    @Pointcut(
            "within(com.suraj.rag.embedding..*)"
                    + " && (@within(org.springframework.web.bind.annotation.RestController)"
                    + " || @within(org.springframework.stereotype.Service)"
                    + " || @within(com.suraj.rag.embedding.platform.aop.Monitored))")
    void monitoredBeans() {
        // pointcut only
    }

    @Around("monitoredBeans() && execution(public * *(..))")
    public Object time(ProceedingJoinPoint joinPoint) throws Throwable {
        String type = joinPoint.getSignature().getDeclaringType().getSimpleName();
        String method = joinPoint.getSignature().getName();
        long start = System.nanoTime();
        String outcome = SUCCESS;
        try {
            return joinPoint.proceed();
        } catch (Throwable throwable) {
            outcome = FAILURE;
            log.debug(
                    "Call failed: {}.{} error={}",
                    type,
                    method,
                    throwable.getClass().getSimpleName());
            throw throwable;
        } finally {
            long elapsed = System.nanoTime() - start;
            record(type, method, outcome, elapsed);
        }
    }

    private void record(String type, String method, String outcome, long elapsedNanos) {
        Timer.builder(TIMER_NAME)
                .tag(TAG_CLASS, type)
                .tag(TAG_METHOD, method)
                .tag(TAG_OUTCOME, outcome)
                .register(meterRegistry)
                .record(Duration.ofNanos(elapsedNanos));
        long millis = Duration.ofNanos(elapsedNanos).toMillis();
        if (millis >= slowThreshold.toMillis()) {
            log.warn("Slow call: {}.{} took {} ms", type, method, millis);
        } else if (log.isDebugEnabled()) {
            log.debug("Call finished: {}.{} took {} ms", type, method, millis);
        }
    }
}

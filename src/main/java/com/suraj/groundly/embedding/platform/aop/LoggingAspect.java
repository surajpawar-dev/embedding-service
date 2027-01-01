package com.suraj.groundly.embedding.platform.aop;

import com.suraj.groundly.embedding.platform.config.PlatformProperties;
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

    static final String TIMER_NAME = "groundly.method.calls";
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
            "within(com.suraj.groundly.embedding..*)"
                    + " && (@within(org.springframework.web.bind.annotation.RestController)"
                    + " || @within(org.springframework.stereotype.Service)"
                    + " || @within(com.suraj.groundly.embedding.platform.aop.Monitored))")
    void monitoredBeans() {
        // pointcut only
    }

    @Around("monitoredBeans() && execution(public * *(..))")
    public Object time(ProceedingJoinPoint joinPoint) throws Throwable {
        String type = joinPoint.getSignature().getDeclaringType().getSimpleName();
        String method = joinPoint.getSignature().getName();
        long start = System.nanoTime();
        boolean succeeded = false;
        try {
            Object result = joinPoint.proceed();
            succeeded = true;
            return result;
        } finally {
            long elapsed = System.nanoTime() - start;
            recordCall(type, method, succeeded ? SUCCESS : FAILURE, elapsed);
        }
    }

    private void recordCall(String type, String method, String outcome, long elapsedNanos) {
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

package com.suraj.groundly.embedding.platform.aop;

import com.suraj.groundly.embedding.platform.PlatformConstants;
import com.suraj.groundly.embedding.platform.web.CorrelationIds;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Writes one line to the AUDIT log for every method marked {@link Audited}. */
@Aspect
@Component
public class AuditAspect {

    private static final Logger audit = LoggerFactory.getLogger(PlatformConstants.AUDIT_LOGGER);
    private static final String ANONYMOUS = "anonymous";

    @Around("@annotation(audited)")
    public Object audit(ProceedingJoinPoint joinPoint, Audited audited) throws Throwable {
        String actor = currentActor();
        String action = audited.action();
        String failure = null;
        try {
            return joinPoint.proceed();
        } catch (Exception | Error throwable) {
            failure = throwable.getClass().getSimpleName();
            throw throwable;
        } finally {
            writeAuditLine(action, actor, failure);
        }
    }

    private static void writeAuditLine(String action, String actor, String failure) {
        if (!audit.isInfoEnabled()) {
            return;
        }
        String correlationId = CorrelationIds.current();
        if (failure == null) {
            audit.info(
                    "action={} actor={} outcome=SUCCESS correlationId={}",
                    action,
                    actor,
                    correlationId);
        } else {
            audit.info(
                    "action={} actor={} outcome=FAILURE error={} correlationId={}",
                    action,
                    actor,
                    failure,
                    correlationId);
        }
    }

    private static String currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null || !authentication.isAuthenticated()
                ? ANONYMOUS
                : authentication.getName();
    }
}

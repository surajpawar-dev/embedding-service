package com.suraj.rag.embedding.platform.aop;

import com.suraj.rag.embedding.platform.PlatformConstants;
import com.suraj.rag.embedding.platform.web.CorrelationIds;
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
        try {
            Object result = joinPoint.proceed();
            audit.info(
                    "action={} actor={} outcome=SUCCESS correlationId={}",
                    audited.action(),
                    actor,
                    CorrelationIds.current());
            return result;
        } catch (Throwable throwable) {
            audit.info(
                    "action={} actor={} outcome=FAILURE error={} correlationId={}",
                    audited.action(),
                    actor,
                    throwable.getClass().getSimpleName(),
                    CorrelationIds.current());
            throw throwable;
        }
    }

    private static String currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null || !authentication.isAuthenticated()
                ? ANONYMOUS
                : authentication.getName();
    }
}

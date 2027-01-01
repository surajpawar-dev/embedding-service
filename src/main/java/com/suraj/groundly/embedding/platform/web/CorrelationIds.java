package com.suraj.groundly.embedding.platform.web;

import com.suraj.groundly.embedding.platform.PlatformConstants;
import java.util.UUID;
import org.slf4j.MDC;

/** Reads the correlation id of the current request or message. */
public final class CorrelationIds {

    private CorrelationIds() {}

    public static String current() {
        return MDC.get(PlatformConstants.MDC_CORRELATION_ID);
    }

    public static String currentOrNew() {
        String id = current();
        return id == null || id.isBlank() ? UUID.randomUUID().toString() : id;
    }
}

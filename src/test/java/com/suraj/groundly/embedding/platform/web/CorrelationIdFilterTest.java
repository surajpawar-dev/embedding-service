package com.suraj.groundly.embedding.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.embedding.platform.PlatformConstants;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @Test
    void keepsAWellFormedCallerIdAndClearsTheLogContextAfterwards() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(PlatformConstants.CORRELATION_ID_HEADER, "abc-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> seen = new AtomicReference<>();

        filter.doFilter(
                request,
                response,
                (req, res) -> seen.set(MDC.get(PlatformConstants.MDC_CORRELATION_ID)));

        assertThat(seen.get()).isEqualTo("abc-123");
        assertThat(response.getHeader(PlatformConstants.CORRELATION_ID_HEADER))
                .isEqualTo("abc-123");
        assertThat(MDC.get(PlatformConstants.MDC_CORRELATION_ID)).isNull();
    }

    @Test
    void replacesAMissingOrUnsafeIdWithANewOne() {
        assertThat(CorrelationIdFilter.resolve(null)).hasSize(36);
        assertThat(CorrelationIdFilter.resolve("bad id\nwith newline")).hasSize(36);
        assertThat(CorrelationIdFilter.resolve("x".repeat(65))).hasSize(36);
    }

    @Test
    void currentOrNewFallsBackToANewIdOutsideARequest() {
        MDC.clear();
        assertThat(CorrelationIds.current()).isNull();
        assertThat(CorrelationIds.currentOrNew()).hasSize(36);
        MDC.put(PlatformConstants.MDC_CORRELATION_ID, "known");
        assertThat(CorrelationIds.currentOrNew()).isEqualTo("known");
        MDC.clear();
    }
}

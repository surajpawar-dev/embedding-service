package com.suraj.groundly.embedding.platform.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.embedding.platform.PlatformConstants;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class BoundedExecutorsTest {

    @Test
    void settingsFallBackToSafeDefaults() {
        PoolSettings settings = new PoolSettings(0, 0, 0, null, null);
        assertThat(settings.coreSize()).isEqualTo(4);
        assertThat(settings.maxSize()).isEqualTo(4);
        assertThat(settings.queueCapacity()).isEqualTo(100);
        assertThat(settings.keepAlive()).isEqualTo(Duration.ofSeconds(60));
        assertThat(settings.awaitTermination()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void tasksSeeTheSubmittersLogContextAndUserButPoolThreadsStayClean() throws Exception {
        ThreadPoolTaskExecutor executor =
                BoundedExecutors.create(
                        "test-", new PoolSettings(1, 1, 5, Duration.ofSeconds(1), null));
        try {
            MDC.put(PlatformConstants.MDC_CORRELATION_ID, "corr-1");
            SecurityContextHolder.getContext()
                    .setAuthentication(
                            new UsernamePasswordAuthenticationToken("user-1", null, List.of()));

            CompletableFuture<String> seen =
                    CompletableFuture.supplyAsync(
                            () ->
                                    MDC.get(PlatformConstants.MDC_CORRELATION_ID)
                                            + "/"
                                            + SecurityContextHolder.getContext()
                                                    .getAuthentication()
                                                    .getName()
                                            + "/"
                                            + Thread.currentThread().getName(),
                            executor);
            assertThat(seen.get(5, TimeUnit.SECONDS)).startsWith("corr-1/user-1/test-");

            MDC.clear();
            SecurityContextHolder.clearContext();
            CompletableFuture<String> after =
                    CompletableFuture.supplyAsync(
                            () -> String.valueOf(MDC.get(PlatformConstants.MDC_CORRELATION_ID)),
                            executor);
            assertThat(after.get(5, TimeUnit.SECONDS)).isEqualTo("null");
        } finally {
            executor.shutdown();
            MDC.clear();
            SecurityContextHolder.clearContext();
        }
    }
}

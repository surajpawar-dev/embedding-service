package com.suraj.groundly.embedding.platform.aop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.groundly.embedding.platform.config.PlatformProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

class LoggingAspectTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private Worker proxy(Duration slowThreshold) {
        PlatformProperties properties =
                new PlatformProperties(
                        new PlatformProperties.Logging(true, slowThreshold), null, null);
        AspectJProxyFactory factory = new AspectJProxyFactory(new Worker());
        factory.addAspect(new LoggingAspect(registry, properties));
        return factory.getProxy();
    }

    @Test
    void recordsATimerWithTheOutcome() {
        Worker worker = proxy(Duration.ofMillis(0));

        assertThat(worker.work()).isEqualTo("done");
        assertThatThrownBy(worker::fail).isInstanceOf(IllegalStateException.class);

        assertThat(
                        registry.get(LoggingAspect.TIMER_NAME)
                                .tag("method", "work")
                                .tag("outcome", "success")
                                .timer()
                                .count())
                .isEqualTo(1);
        assertThat(
                        registry.get(LoggingAspect.TIMER_NAME)
                                .tag("method", "fail")
                                .tag("outcome", "failure")
                                .timer()
                                .count())
                .isEqualTo(1);
    }

    @Test
    void fastCallsAreTimedToo() {
        proxy(Duration.ofMinutes(1)).work();
        assertThat(registry.get(LoggingAspect.TIMER_NAME).tag("method", "work").timer().count())
                .isEqualTo(1);
    }

    @Monitored
    public static class Worker {
        public String work() {
            return "done";
        }

        public String fail() {
            throw new IllegalStateException("broken");
        }
    }
}

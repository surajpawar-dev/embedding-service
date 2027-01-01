package com.suraj.groundly.embedding.platform.aop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class AuditAspectTest {

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private Action proxy() {
        AspectJProxyFactory factory = new AspectJProxyFactory(new Action());
        factory.addAspect(new AuditAspect());
        return factory.getProxy();
    }

    @Test
    void passesResultsAndErrorsThroughForSignedInAndAnonymousCallers() {
        Action action = proxy();
        assertThat(action.run()).isEqualTo("ok");

        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken("user-1", null, List.of()));
        assertThat(action.run()).isEqualTo("ok");
        assertThatThrownBy(action::fail).isInstanceOf(IllegalArgumentException.class);
    }

    public static class Action {
        @Audited(action = "TEST_RUN")
        public String run() {
            return "ok";
        }

        @Audited(action = "TEST_FAIL")
        public String fail() {
            throw new IllegalArgumentException("nope");
        }
    }
}

package com.suraj.groundly.embedding.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class CallerTest {

    private final Caller caller = new Caller();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void withoutLoginEveryoneSeesEverything() {
        assertThat(caller.id()).isEmpty();
        assertThat(caller.ownerScope()).isEmpty();
        assertThat(caller.canSee("anyone")).isTrue();
    }

    @Test
    void aPersonSeesOnlyTheirOwnDocuments() {
        signIn("user-1", List.of("USER"));

        assertThat(caller.id()).contains("user-1");
        assertThat(caller.ownerScope()).contains("user-1");
        assertThat(caller.canSee("user-1")).isTrue();
        assertThat(caller.canSee("user-2")).isFalse();
        assertThat(caller.canSee(null)).isFalse();
    }

    @Test
    void servicesAndAdminsSeeEverything() {
        signIn("groundly-embedding-service", List.of(Caller.ROLE_SERVICE));
        assertThat(caller.ownerScope()).isEmpty();

        signIn("admin-1", List.of("USER", Caller.ROLE_ADMIN));
        assertThat(caller.canSee("user-2")).isTrue();
    }

    @Test
    void aTokenWithoutRolesIsTreatedAsAPerson() {
        signIn("user-3", null);

        assertThat(caller.ownerScope()).contains("user-3");
    }

    @Test
    void anotherKindOfLoginSeesEverything() {
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken("local", "n/a"));

        assertThat(caller.ownerScope()).isEmpty();
    }

    private static void signIn(String subject, List<String> roles) {
        Jwt.Builder jwt = Jwt.withTokenValue("token").header("alg", "RS256").subject(subject);
        if (roles != null) {
            jwt.claim(Caller.ROLES_CLAIM, roles);
        }
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(jwt.build()));
    }
}

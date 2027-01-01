package com.suraj.groundly.embedding.platform.security;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Who is calling, read from the token that groundly-auth-service signed. People see only their own
 * documents; other services and admins see all of them, and so does everyone when login is off.
 */
@Component
public class Caller {

    public static final String ROLES_CLAIM = "roles";
    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_SERVICE = "SERVICE";

    private static final Set<String> SEES_EVERYTHING = Set.of(ROLE_ADMIN, ROLE_SERVICE);

    /** The signed-in person's id, when the call carries a person's token. */
    public Optional<String> id() {
        return token().map(token -> token.getToken().getSubject());
    }

    /**
     * The owner whose documents this caller may see, or empty when the caller may see every
     * document.
     */
    public Optional<String> ownerScope() {
        return token().filter(token -> !seesEverything(roles(token)))
                .map(t -> t.getToken().getSubject());
    }

    /** The signed-in person's own token, when the caller is a person and not a service or admin. */
    public Optional<String> personToken() {
        return token().filter(token -> !seesEverything(roles(token)))
                .map(token -> token.getToken().getTokenValue());
    }

    /** Whether this caller may see a document that {@code ownerId} owns. */
    public boolean canSee(String ownerId) {
        return ownerScope().map(scope -> scope.equals(ownerId)).orElse(true);
    }

    private static Optional<JwtAuthenticationToken> token() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication instanceof JwtAuthenticationToken token
                ? Optional.of(token)
                : Optional.empty();
    }

    private static Collection<String> roles(JwtAuthenticationToken token) {
        List<String> roles = token.getToken().getClaimAsStringList(ROLES_CLAIM);
        return roles == null ? List.of() : roles;
    }

    private static boolean seesEverything(Collection<String> roles) {
        return roles.stream().anyMatch(SEES_EVERYTHING::contains);
    }
}

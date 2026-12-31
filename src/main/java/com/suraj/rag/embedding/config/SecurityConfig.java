package com.suraj.rag.embedding.config;

import com.suraj.rag.embedding.common.ApiPaths;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    /**
     * With {@code SECURITY_JWT_ENABLED=true} every API call needs a token from rag-auth-service.
     * Health and the API docs stay open.
     */
    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, SecurityProperties securityProperties) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        if (securityProperties.enabled()) {
            http.authorizeHttpRequests(
                            auth ->
                                    auth.requestMatchers(
                                                    ApiPaths.ACTUATOR_HEALTH,
                                                    ApiPaths.HEALTH,
                                                    ApiPaths.OPENAPI,
                                                    ApiPaths.SWAGGER_UI,
                                                    "/error")
                                            .permitAll()
                                            .anyRequest()
                                            .authenticated())
                    .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()));
        } else {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        }
        return http.build();
    }

    /**
     * Checks tokens from rag-auth-service: signature (keys fetched on first use and cached),
     * expiry, issuer and audience.
     */
    @Bean
    @ConditionalOnProperty(prefix = "security.jwt", name = "enabled", havingValue = "true")
    JwtDecoder jwtDecoder(SecurityProperties properties) {
        NimbusJwtDecoder decoder =
                NimbusJwtDecoder.withJwkSetUri(properties.resolvedJwkSetUri()).build();
        OAuth2TokenValidator<Jwt> audience =
                jwt -> {
                    List<String> audiences = jwt.getAudience();
                    return audiences != null && audiences.contains(properties.audience())
                            ? OAuth2TokenValidatorResult.success()
                            : OAuth2TokenValidatorResult.failure(
                                    new OAuth2Error(
                                            "invalid_token",
                                            "The token is not meant for this platform",
                                            null));
                };
        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(properties.issuerUri()), audience));
        return decoder;
    }
}

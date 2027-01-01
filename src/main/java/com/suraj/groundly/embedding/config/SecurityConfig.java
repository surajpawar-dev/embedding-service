package com.suraj.groundly.embedding.config;

import com.suraj.groundly.embedding.common.ApiPaths;
import com.suraj.groundly.embedding.platform.security.ProblemSecurityHandlers;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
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
import org.springframework.web.cors.CorsConfigurationSource;

@Configuration
public class SecurityConfig {

    private static final String INVALID_TOKEN = "invalid_token";
    private static final String WRONG_AUDIENCE = "The token is not meant for this platform";

    /**
     * With {@code SECURITY_JWT_ENABLED=true} every API call needs a token from
     * groundly-auth-service. Health and the API docs stay open.
     */
    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityProperties securityProperties,
            ProblemSecurityHandlers problemHandlers,
            CorsConfigurationSource corsConfigurationSource)
            throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .exceptionHandling(
                        errors ->
                                errors.authenticationEntryPoint(problemHandlers.entryPoint())
                                        .accessDeniedHandler(problemHandlers.accessDeniedHandler()))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        if (securityProperties.enabled()) {
            http.authorizeHttpRequests(
                            auth ->
                                    auth.requestMatchers(
                                                    ApiPaths.ACTUATOR_HEALTH,
                                                    ApiPaths.ACTUATOR_INFO,
                                                    ApiPaths.ACTUATOR_PROMETHEUS,
                                                    ApiPaths.HEALTH,
                                                    ApiPaths.OPENAPI,
                                                    ApiPaths.SWAGGER_UI,
                                                    ApiPaths.SWAGGER_HTML,
                                                    ApiPaths.ERROR)
                                            .permitAll()
                                            .anyRequest()
                                            .authenticated())
                    .oauth2ResourceServer(
                            oauth2 ->
                                    oauth2.jwt(Customizer.withDefaults())
                                            .authenticationEntryPoint(problemHandlers.entryPoint())
                                            .accessDeniedHandler(
                                                    problemHandlers.accessDeniedHandler()));
        } else {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        }
        return http.build();
    }

    /**
     * Checks tokens from groundly-auth-service: signature (keys fetched on first use and cached),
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
                                    new OAuth2Error(INVALID_TOKEN, WRONG_AUDIENCE, null));
                };
        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(properties.issuerUri()), audience));
        return decoder;
    }
}

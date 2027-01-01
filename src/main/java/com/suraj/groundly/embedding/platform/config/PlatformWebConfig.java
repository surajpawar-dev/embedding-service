package com.suraj.groundly.embedding.platform.config;

import com.suraj.groundly.embedding.platform.concurrency.ContextPropagatingTaskDecorator;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/** CORS, API docs and context propagation for the auto-configured task executor. */
@Configuration
@EnableConfigurationProperties(PlatformProperties.class)
public class PlatformWebConfig {

    private static final String BEARER_SCHEME = "bearerAuth";
    private static final String ALL_PATHS = "/**";
    private static final List<String> DEFAULT_METHODS =
            List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
    private static final List<String> DEFAULT_HEADERS =
            List.of("Authorization", "Content-Type", "X-Correlation-Id");

    /** Spring Boot applies this to its task executor, so @Async work keeps the log context. */
    @Bean
    TaskDecorator contextPropagatingTaskDecorator() {
        return new ContextPropagatingTaskDecorator();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(PlatformProperties properties) {
        PlatformProperties.Cors cors = properties.cors();
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(cors.allowedOrigins());
        configuration.setAllowedMethods(
                cors.allowedMethods().isEmpty() ? DEFAULT_METHODS : cors.allowedMethods());
        configuration.setAllowedHeaders(
                cors.allowedHeaders().isEmpty() ? DEFAULT_HEADERS : cors.allowedHeaders());
        configuration.setExposedHeaders(List.of("X-Correlation-Id", "Location"));
        configuration.setMaxAge(cors.maxAgeSeconds());
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration(ALL_PATHS, configuration);
        return source;
    }

    @Bean
    OpenAPI openApi(PlatformProperties properties) {
        PlatformProperties.Api api = properties.api();
        return new OpenAPI()
                .info(
                        new Info()
                                .title(api.title())
                                .description(api.description())
                                .version(api.version()))
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        BEARER_SCHEME,
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }
}

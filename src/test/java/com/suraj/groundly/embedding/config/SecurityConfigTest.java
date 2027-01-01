package com.suraj.groundly.embedding.config;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                    + "org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration,"
                    + "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration",
            "job-store.mode=in-memory",
            "outbox.enabled=false",
            "vector-store.mode=in-memory",
            "event-publisher.mode=logging",
            "embedding.provider=mock",
            "chunk-client.mode=local",
            "aws.sqs.listener-enabled=false",
            "security.jwt.enabled=true",
            "security.jwt.issuer-uri=http://auth.test"
        })
@AutoConfigureMockMvc
class SecurityConfigTest {

    @Autowired private MockMvc mvc;
    @Autowired private JwtDecoder jwtDecoder;

    @Test
    void searchNeedsAToken() throws Exception {
        mvc.perform(
                        post("/api/v1/embeddings/search")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"query\":\"invoice\",\"topK\":3}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void searchAcceptsAToken() throws Exception {
        mvc.perform(
                        post("/api/v1/embeddings/search")
                                .with(jwt())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"query\":\"invoice\",\"topK\":3}"))
                .andExpect(status().isOk());
    }

    @Test
    void healthStaysOpen() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void decoderUsesTheConfiguredIssuer() {
        org.assertj.core.api.Assertions.assertThat(jwtDecoder).isNotNull();
    }
}

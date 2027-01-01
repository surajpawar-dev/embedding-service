package com.suraj.groundly.embedding;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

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
            "aws.sqs.listener-enabled=false"
        })
class GroundlyEmbeddingServiceApplicationTests {

    @Test
    void contextLoads(@Autowired ApplicationContext context) {
        assertThat(context.getBean(GroundlyEmbeddingServiceApplication.class)).isNotNull();
    }
}

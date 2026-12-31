package com.suraj.rag.embedding;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class RagEmbeddingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(RagEmbeddingServiceApplication.class, args);
    }
}

package com.suraj.groundly.embedding;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class GroundlyEmbeddingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(GroundlyEmbeddingServiceApplication.class, args);
    }
}

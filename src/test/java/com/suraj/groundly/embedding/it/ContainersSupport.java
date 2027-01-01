package com.suraj.groundly.embedding.it;

import com.suraj.groundly.embedding.support.StubServer;
import java.time.Duration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;

/**
 * Real Postgres, OpenSearch and SQS (LocalStack) for the integration tests, started once per test
 * run and shared by every test class.
 */
final class ContainersSupport {

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16")
                    .withDatabaseName("embedding")
                    .withUsername("embedding")
                    .withPassword("embedding");

    static final GenericContainer<?> OPENSEARCH =
            new GenericContainer<>("opensearchproject/opensearch:2")
                    .withEnv("discovery.type", "single-node")
                    .withEnv("DISABLE_SECURITY_PLUGIN", "true")
                    .withEnv("DISABLE_INSTALL_DEMO_CONFIG", "true")
                    .withEnv("OPENSEARCH_JAVA_OPTS", "-Xms512m -Xmx512m")
                    .withExposedPorts(9200)
                    .waitingFor(
                            Wait.forHttp("/_cluster/health")
                                    .forPort(9200)
                                    .withStartupTimeout(Duration.ofMinutes(3)));

    static final LocalStackContainer LOCALSTACK =
            new LocalStackContainer(DockerImageName.parse("localstack/localstack:3"))
                    .withServices(LocalStackContainer.Service.SQS);

    /** Stands in for Ollama's embedding endpoint. */
    static final StubServer OLLAMA = new StubServer();

    /** Stands in for the document processing service's chunk API. */
    static final StubServer DOCUMENT_SERVICE = new StubServer();

    static final String DOCUMENT_READY_QUEUE = "document-ready";
    static final String EMBEDDING_CREATED_QUEUE = "embedding-created";
    static final String DOCUMENT_DELETED_QUEUE = "document-deleted";

    static {
        POSTGRES.start();
        OPENSEARCH.start();
        LOCALSTACK.start();
        System.setProperty("aws.accessKeyId", LOCALSTACK.getAccessKey());
        System.setProperty("aws.secretAccessKey", LOCALSTACK.getSecretKey());
        OLLAMA.handle("/api/embed", FakeEmbeddings::reply);
    }

    private ContainersSupport() {}

    static SqsClient sqs() {
        return SqsClient.builder()
                .endpointOverride(LOCALSTACK.getEndpoint())
                .region(Region.of(LOCALSTACK.getRegion()))
                .credentialsProvider(
                        StaticCredentialsProvider.create(
                                AwsBasicCredentials.create(
                                        LOCALSTACK.getAccessKey(), LOCALSTACK.getSecretKey())))
                .build();
    }

    static String queueUrl(String name) {
        try (SqsClient sqs = sqs()) {
            return sqs.createQueue(request -> request.queueName(name)).queueUrl();
        }
    }

    static void register(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add(
                "opensearch.endpoint",
                () -> "http://" + OPENSEARCH.getHost() + ":" + OPENSEARCH.getMappedPort(9200));
        registry.add("opensearch.bootstrap.shards", () -> "1");
        registry.add("opensearch.bootstrap.replicas", () -> "0");
        registry.add("opensearch.bootstrap.refresh-interval", () -> "1s");
        registry.add("aws.region", LOCALSTACK::getRegion);
        registry.add("aws.sqs.endpoint", () -> LOCALSTACK.getEndpoint().toString());
        registry.add("aws.sqs.listener-enabled", () -> "true");
        registry.add("aws.sqs.wait-time-seconds", () -> "1");
        registry.add("aws.sqs.retry-base-delay-seconds", () -> "1");
        registry.add("aws.sqs.document-ready-queue-url", () -> queueUrl(DOCUMENT_READY_QUEUE));
        registry.add("aws.sqs.document-deleted-queue-url", () -> queueUrl(DOCUMENT_DELETED_QUEUE));
        registry.add(
                "aws.sqs.embedding-created-queue-url", () -> queueUrl(EMBEDDING_CREATED_QUEUE));
        registry.add("app.ollama.base-url", OLLAMA::url);
        registry.add("app.document-service.base-url", DOCUMENT_SERVICE::url);
        registry.add("security.jwt.enabled", () -> "false");
    }
}

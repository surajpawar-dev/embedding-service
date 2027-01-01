package com.suraj.groundly.embedding.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.embedding.config.EmbeddingProperties;
import com.suraj.groundly.embedding.domain.EmbeddingVector;
import com.suraj.groundly.embedding.domain.SearchFilter;
import com.suraj.groundly.embedding.port.outbound.VectorStorePort;
import com.suraj.groundly.embedding.support.StubServer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;

/**
 * Runs the whole embedding flow against real Postgres, OpenSearch and SQS: a document-ready message
 * arrives, chunks are fetched and embedded, vectors are stored and searchable, and an
 * embedding-created event goes out.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EmbeddingPipelineIT {

    private static final String EMBEDDINGS = "/api/v1/embeddings";

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        ContainersSupport.register(registry);
    }

    @Autowired private TestRestTemplate rest;
    @Autowired private ObjectMapper mapper;
    @Autowired private VectorStorePort vectorStore;
    @Autowired private EmbeddingProperties embeddingProperties;

    @Test
    void aReadyDocumentIsEmbeddedSearchableAndAnnounced() throws Exception {
        UUID documentId = UUID.randomUUID();
        List<UUID> chunkIds =
                serveDocument(
                        documentId,
                        "The Atlas X2 router has a five year warranty on parts and labour.",
                        "Invoice INV-3107 from Northwind totals INR 247,800 and is due in March.",
                        "Employees get eighteen days of paid leave every calendar year.");

        String body = readyEvent(documentId, 3);
        try (SqsClient sqs = ContainersSupport.sqs()) {
            sqs.sendMessage(
                    request ->
                            request.queueUrl(
                                            ContainersSupport.queueUrl(
                                                    ContainersSupport.DOCUMENT_READY_QUEUE))
                                    .messageBody(body));
        }

        await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(500))
                .untilAsserted(
                        () ->
                                assertThat(status(documentId).path("status").asText())
                                        .isEqualTo("READY"));
        JsonNode status = status(documentId);
        assertThat(status.path("totalChunks").asLong()).isEqualTo(3);
        assertThat(status.path("completedChunks").asLong()).isEqualTo(3);

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(
                        () -> {
                            JsonNode hybrid =
                                    search(
                                            Map.of(
                                                    "query",
                                                    "router warranty",
                                                    "topK",
                                                    3,
                                                    "documentIds",
                                                    List.of(documentId),
                                                    "mode",
                                                    "hybrid"));
                            assertThat(hybrid.path("mode").asText()).isEqualTo("HYBRID");
                            assertThat(hybrid.at("/matches/0/chunkId").asText())
                                    .isEqualTo(chunkIds.get(0).toString());
                        });

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(
                        () -> {
                            JsonNode vector =
                                    search(
                                            Map.of(
                                                    "query",
                                                    "Northwind invoice total",
                                                    "topK",
                                                    2,
                                                    "documentIds",
                                                    List.of(documentId),
                                                    "mode",
                                                    "vector"));
                            assertThat(vector.path("mode").asText()).isEqualTo("VECTOR");
                            assertThat(vector.at("/matches/0/chunkId").asText())
                                    .as("vector matches for chunks %s: %s", chunkIds, vector)
                                    .isEqualTo(chunkIds.get(1).toString());
                            assertThat(vector.at("/matches/0/content").asText())
                                    .contains("INV-3107");
                        });

        JsonNode event = awaitEmbeddingCreated(documentId);
        assertThat(event.path("eventType").asText()).isNotBlank();
        assertThat(event.path("chunkIds")).hasSize(3);
        assertThat(event.path("embeddingDimension").asInt()).isEqualTo(FakeEmbeddings.DIMENSION);

        UUID firstChunk = chunkIds.get(0);
        ResponseEntity<String> found =
                rest.getForEntity(EMBEDDINGS + "/" + firstChunk, String.class);
        assertThat(found.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(mapper.readTree(found.getBody()).path("documentId").asText())
                .isEqualTo(documentId.toString());

        rest.delete(EMBEDDINGS + "/" + firstChunk);
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(
                        () -> {
                            JsonNode afterDelete =
                                    search(
                                            Map.of(
                                                    "query",
                                                    "router warranty",
                                                    "topK",
                                                    3,
                                                    "documentIds",
                                                    List.of(documentId)));
                            afterDelete
                                    .path("matches")
                                    .forEach(
                                            match ->
                                                    assertThat(match.path("chunkId").asText())
                                                            .isNotEqualTo(firstChunk.toString()));
                        });
    }

    @Test
    void searchOnlyReturnsTheDocumentsAskedFor() throws Exception {
        UUID wanted = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        serveDocument(wanted, "The cafeteria opens at eight in the morning.");
        embedThroughTheApi(wanted, 1);
        serveDocument(other, "The cafeteria opens at eight in the morning on weekdays.");
        embedThroughTheApi(other, 1);

        JsonNode result =
                search(
                        Map.of(
                                "query",
                                "cafeteria opens",
                                "topK",
                                5,
                                "documentIds",
                                List.of(wanted)));

        assertThat(result.path("matches")).isNotEmpty();
        result.path("matches")
                .forEach(
                        match ->
                                assertThat(match.path("documentId").asText())
                                        .isEqualTo(wanted.toString()));
    }

    @Test
    void openSearchKeepsTheOwnerAndFiltersByIt() throws Exception {
        UUID documentId = UUID.randomUUID();
        UUID chunkId = ownedDocument(documentId, "user-1", "The parking garage closes at ten.");
        embedThroughTheApi(documentId, 1);
        String model = embeddingProperties.model();

        assertThat(vectorStore.findByChunkId(chunkId))
                .get()
                .extracting(EmbeddingVector::ownerId)
                .isEqualTo("user-1");
        assertThat(
                        vectorStore.keywordSearch(
                                "parking garage", 5, new SearchFilter(List.of(), "user-2", model)))
                .isEmpty();
        assertThat(
                        vectorStore.keywordSearch(
                                "parking garage", 5, new SearchFilter(List.of(), "user-1", model)))
                .extracting(hit -> hit.vector().chunkId())
                .containsExactly(chunkId);
    }

    @Test
    void openSearchFindsADocumentSharedWithTheCaller() throws Exception {
        UUID documentId = UUID.randomUUID();
        UUID chunkId = ownedDocument(documentId, "user-1", "Visitors sign in at the front desk.");
        embedThroughTheApi(documentId, 1);
        String model = embeddingProperties.model();
        List<UUID> asked = List.of(documentId);

        assertThat(
                        vectorStore.keywordSearch(
                                "front desk", 5, new SearchFilter(asked, "user-2", model)))
                .isEmpty();
        assertThat(
                        vectorStore.hybridSearch(
                                "front desk",
                                vectorStore.findByChunkId(chunkId).orElseThrow().embedding(),
                                5,
                                new SearchFilter(asked, "user-2", model, asked)))
                .extracting(hit -> hit.vector().chunkId())
                .containsExactly(chunkId);
    }

    @Test
    void aDeletedDocumentLeavesTheSearchIndex() throws Exception {
        UUID documentId = UUID.randomUUID();
        UUID chunkId = ownedDocument(documentId, "user-1", "The rooftop garden opens on Fridays.");
        embedThroughTheApi(documentId, 1);
        assertThat(vectorStore.findByChunkId(chunkId)).isPresent();

        String body =
                mapper.writeValueAsString(
                        Map.of(
                                "documentId",
                                documentId,
                                "ownerId",
                                "user-1",
                                "deletedAt",
                                Instant.now().toString()));
        try (SqsClient sqs = ContainersSupport.sqs()) {
            sqs.sendMessage(
                    request ->
                            request.queueUrl(
                                            ContainersSupport.queueUrl(
                                                    ContainersSupport.DOCUMENT_DELETED_QUEUE))
                                    .messageBody(body));
        }

        await().atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(500))
                .untilAsserted(
                        () -> {
                            assertThat(vectorStore.findByChunkId(chunkId)).isEmpty();
                            assertThat(status(documentId).path("status").asText())
                                    .isEqualTo("PENDING");
                        });
    }

    @Test
    void aSearchWithoutAQuestionIsRejected() {
        ResponseEntity<String> response =
                rest.postForEntity(EMBEDDINGS + "/search", Map.of("topK", 3), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void anUnknownDocumentIsStillPending() throws Exception {
        JsonNode status = status(UUID.randomUUID());

        assertThat(status.path("status").asText()).isEqualTo("PENDING");
        assertThat(status.path("totalChunks").asLong()).isZero();
    }

    private void embedThroughTheApi(UUID documentId, int chunks) {
        ResponseEntity<String> accepted =
                rest.postForEntity(
                        EMBEDDINGS + "/events/document-ready",
                        mapper.convertValue(
                                Map.of(
                                        "documentId",
                                        documentId,
                                        "checksum",
                                        "abc123",
                                        "chunkCount",
                                        chunks,
                                        "readyAt",
                                        Instant.now().toString()),
                                Map.class),
                        String.class);
        assertThat(accepted.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(500))
                .untilAsserted(
                        () ->
                                assertThat(status(documentId).path("status").asText())
                                        .isEqualTo("READY"));
    }

    private UUID ownedDocument(UUID documentId, String ownerId, String text) throws Exception {
        return serveOwnedDocument(documentId, ownerId, text).getFirst();
    }

    private List<UUID> serveDocument(UUID documentId, String... texts) throws Exception {
        return serveOwnedDocument(documentId, null, texts);
    }

    private List<UUID> serveOwnedDocument(UUID documentId, String ownerId, String... texts)
            throws Exception {
        List<UUID> ids = new ArrayList<>();
        List<Map<String, Object>> chunks = new ArrayList<>();
        for (int i = 0; i < texts.length; i++) {
            UUID id = UUID.randomUUID();
            ids.add(id);
            Map<String, Object> chunk = new LinkedHashMap<>();
            chunk.put("id", id);
            chunk.put("documentId", documentId);
            chunk.put("chunkOrder", i);
            chunk.put("content", texts[i]);
            chunk.put("checksum", "c" + i);
            chunk.put("pageNumber", 1);
            chunk.put("title", "Test document");
            chunk.put("language", "en");
            chunk.put("source", "test.pdf");
            chunk.put("metadata", Map.of("fileName", "test.pdf"));
            chunk.put("createdAt", Instant.now().toString());
            chunk.put("ownerId", ownerId);
            chunks.add(chunk);
        }
        String document =
                mapper.writeValueAsString(
                        Map.of(
                                "id",
                                documentId,
                                "checksum",
                                "abc123",
                                "status",
                                "READY",
                                "chunkCount",
                                texts.length));
        String page =
                mapper.writeValueAsString(
                        Map.of(
                                "content",
                                chunks,
                                "page",
                                0,
                                "size",
                                200,
                                "totalElements",
                                texts.length,
                                "totalPages",
                                1,
                                "first",
                                true,
                                "last",
                                true));
        StubServer documents = ContainersSupport.DOCUMENT_SERVICE;
        documents.handle("/documents/" + documentId, call -> StubServer.Reply.json(document));
        documents.handle(
                "/documents/" + documentId + "/chunks", call -> StubServer.Reply.json(page));
        return ids;
    }

    private String readyEvent(UUID documentId, int chunkCount) throws Exception {
        return mapper.writeValueAsString(
                Map.of(
                        "documentId",
                        documentId,
                        "checksum",
                        "abc123",
                        "chunkCount",
                        chunkCount,
                        "readyAt",
                        Instant.now().toString()));
    }

    private JsonNode status(UUID documentId) throws Exception {
        ResponseEntity<String> response =
                rest.getForEntity(
                        EMBEDDINGS + "/documents/" + documentId + "/status", String.class);
        return response.getStatusCode().is2xxSuccessful()
                ? mapper.readTree(response.getBody())
                : mapper.createObjectNode();
    }

    private JsonNode search(Map<String, Object> request) throws Exception {
        ResponseEntity<String> response =
                rest.postForEntity(EMBEDDINGS + "/search", request, String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return mapper.readTree(response.getBody());
    }

    private JsonNode awaitEmbeddingCreated(UUID documentId) {
        String queueUrl = ContainersSupport.queueUrl(ContainersSupport.EMBEDDING_CREATED_QUEUE);
        JsonNode[] found = new JsonNode[1];
        try (SqsClient sqs = ContainersSupport.sqs()) {
            await().atMost(Duration.ofSeconds(30))
                    .until(
                            () -> {
                                for (Message message :
                                        sqs.receiveMessage(
                                                        request ->
                                                                request.queueUrl(queueUrl)
                                                                        .maxNumberOfMessages(10)
                                                                        .waitTimeSeconds(1))
                                                .messages()) {
                                    JsonNode event = mapper.readTree(message.body());
                                    if (documentId
                                            .toString()
                                            .equals(event.path("documentId").asText())) {
                                        found[0] = event;
                                    }
                                }
                                return found[0] != null;
                            });
        }
        return found[0];
    }
}

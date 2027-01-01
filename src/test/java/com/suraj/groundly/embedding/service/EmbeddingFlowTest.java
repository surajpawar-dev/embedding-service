package com.suraj.groundly.embedding.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.dto.BatchEmbeddingRequest;
import com.suraj.groundly.embedding.dto.ChunkResponse;
import com.suraj.groundly.embedding.dto.DocumentEmbeddingResponse;
import com.suraj.groundly.embedding.dto.EmbeddingResponse;
import com.suraj.groundly.embedding.dto.EmbeddingSearchRequest;
import com.suraj.groundly.embedding.event.ChunksCreatedEvent;
import com.suraj.groundly.embedding.event.DocumentReadyEvent;
import com.suraj.groundly.embedding.exception.EmbeddingGenerationException;
import com.suraj.groundly.embedding.exception.InvalidEmbeddingRequestException;
import com.suraj.groundly.embedding.platform.security.Caller;
import com.suraj.groundly.embedding.port.inbound.CreateBatchEmbeddingsUseCase;
import com.suraj.groundly.embedding.port.inbound.DeleteEmbeddingUseCase;
import com.suraj.groundly.embedding.port.inbound.HandleChunksCreatedEventUseCase;
import com.suraj.groundly.embedding.port.inbound.QueryEmbeddingUseCase;
import com.suraj.groundly.embedding.port.inbound.RemoveDocumentEmbeddingsUseCase;
import com.suraj.groundly.embedding.port.inbound.SearchEmbeddingsUseCase;
import com.suraj.groundly.embedding.port.inbound.StartDocumentEmbeddingUseCase;
import com.suraj.groundly.embedding.port.outbound.ChunkClientPort;
import com.suraj.groundly.embedding.port.outbound.DocumentAccessPort;
import com.suraj.groundly.embedding.port.outbound.EmbeddingGeneratorPort;
import com.suraj.groundly.embedding.port.outbound.QueryEmbeddingCachePort;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/** Runs the whole embedding flow with the in-memory adapters and the mock model. */
@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude="
                    + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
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
@AutoConfigureMockMvc
class EmbeddingFlowTest {

    private static final String CHECKSUM = "a".repeat(64);
    private static final String PROBLEM_JSON = "application/problem+json";

    @MockitoBean private ChunkClientPort chunkClient;
    @MockitoSpyBean private EmbeddingGeneratorPort generator;
    @MockitoSpyBean private QueryEmbeddingCachePort queryCache;
    @MockitoSpyBean private DocumentAccessPort documentAccess;

    @Autowired private StartDocumentEmbeddingUseCase startUseCase;
    @Autowired private CreateBatchEmbeddingsUseCase batchUseCase;
    @Autowired private HandleChunksCreatedEventUseCase chunksCreatedUseCase;
    @Autowired private DeleteEmbeddingUseCase deleteUseCase;
    @Autowired private RemoveDocumentEmbeddingsUseCase removeUseCase;
    @Autowired private QueryEmbeddingUseCase queryUseCase;
    @Autowired private SearchEmbeddingsUseCase searchUseCase;
    @Autowired private MockMvc mockMvc;

    private UUID documentId;
    private List<ChunkResponse> chunks;

    @BeforeEach
    void setUp() {
        reset(generator);
        documentId = UUID.randomUUID();
        chunks =
                IntStream.range(0, 3)
                        .mapToObj(
                                i ->
                                        new ChunkResponse(
                                                UUID.randomUUID(),
                                                documentId,
                                                i,
                                                "Leave policy part " + i,
                                                CHECKSUM,
                                                1,
                                                "Leave",
                                                "Handbook",
                                                "en",
                                                "handbook.pdf",
                                                null,
                                                Map.of(),
                                                Instant.now(),
                                                null))
                        .toList();
        when(chunkClient.fetchAllChunks(documentId)).thenReturn(chunks);
        when(chunkClient.fetchChunks(eq(documentId), anyList()))
                .thenAnswer(
                        call -> {
                            List<UUID> ids = call.getArgument(1);
                            return chunks.stream().filter(c -> ids.contains(c.id())).toList();
                        });
    }

    @Test
    void embedsEveryChunkOfADocumentAndMakesThemSearchable() {
        DocumentEmbeddingResponse response = startUseCase.start(documentId);

        assertThat(response.status()).isEqualTo(EmbeddingStatus.READY);
        assertThat(response.acceptedChunks()).isEqualTo(3);
        assertThat(queryUseCase.findByChunkId(chunks.getFirst().id())).isPresent();
        assertThat(queryUseCase.getDocumentStatus(documentId).status())
                .isEqualTo(EmbeddingStatus.READY);
        assertThat(
                        searchUseCase
                                .search(
                                        new EmbeddingSearchRequest(
                                                "leave policy", 2, List.of(documentId)))
                                .matches())
                .hasSize(2);
    }

    @Test
    void aDeletedDocumentLosesItsVectorsAndRecords() {
        startUseCase.start(documentId);

        removeUseCase.removeDocument(documentId);
        removeUseCase.removeDocument(documentId);

        assertThat(queryUseCase.findByChunkId(chunks.getFirst().id())).isEmpty();
        assertThat(queryUseCase.getDocumentStatus(documentId).totalChunks()).isZero();
        assertThat(
                        searchUseCase
                                .search(
                                        new EmbeddingSearchRequest(
                                                "leave policy", 2, List.of(documentId)))
                                .matches())
                .isEmpty();
    }

    @Test
    void searchOnlyFindsTheSignedInPersonsDocuments() {
        chunks = chunks.stream().map(chunk -> ownedBy(chunk, "user-1")).toList();
        when(chunkClient.fetchAllChunks(documentId)).thenReturn(chunks);
        startUseCase.start(documentId);
        EmbeddingSearchRequest request =
                new EmbeddingSearchRequest("leave policy", 2, List.of(documentId));

        try {
            signIn("user-2");
            assertThat(searchUseCase.search(request).matches()).isEmpty();
            signIn("user-1");
            assertThat(searchUseCase.search(request).matches()).hasSize(2);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void aTeammateSearchesADocumentSharedWithThem() {
        chunks = chunks.stream().map(chunk -> ownedBy(chunk, "user-1")).toList();
        when(chunkClient.fetchAllChunks(documentId)).thenReturn(chunks);
        startUseCase.start(documentId);
        EmbeddingSearchRequest request =
                new EmbeddingSearchRequest("leave policy", 2, List.of(documentId));
        doReturn(List.of(documentId))
                .when(documentAccess)
                .readableDocuments(List.of(documentId), "token");

        try {
            signIn("user-2");
            assertThat(searchUseCase.search(request).matches()).hasSize(2);
            verify(documentAccess).readableDocuments(List.of(documentId), "token");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static void signIn(String userId) {
        Jwt jwt =
                Jwt.withTokenValue("token")
                        .header("alg", "none")
                        .subject(userId)
                        .claim(Caller.ROLES_CLAIM, List.of("USER"))
                        .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private static ChunkResponse ownedBy(ChunkResponse chunk, String ownerId) {
        return new ChunkResponse(
                chunk.id(),
                chunk.documentId(),
                chunk.chunkOrder(),
                chunk.content(),
                chunk.checksum(),
                chunk.pageNumber(),
                chunk.section(),
                chunk.title(),
                chunk.language(),
                chunk.source(),
                chunk.parentChunkId(),
                chunk.metadata(),
                chunk.createdAt(),
                ownerId);
    }

    @Test
    void aRepeatedQuestionUsesTheCachedEmbedding() {
        startUseCase.start(documentId);
        clearInvocations(generator);
        doReturn(Optional.of(new float[] {0.1f, 0.2f, 0.3f}))
                .when(queryCache)
                .find(anyString(), eq("leave policy"));

        assertThat(
                        searchUseCase
                                .search(
                                        new EmbeddingSearchRequest(
                                                "leave policy", 2, List.of(documentId)))
                                .matches())
                .isNotNull();
        verify(generator, never()).embed(anyList(), anyString());
    }

    @Test
    void aNewQuestionIsEmbeddedAndKept() {
        startUseCase.start(documentId);

        searchUseCase.search(new EmbeddingSearchRequest("parental leave", 2, List.of(documentId)));

        verify(queryCache).store(anyString(), eq("parental leave"), any(float[].class));
    }

    @Test
    void skipsADocumentVersionThatIsAlreadyEmbedded() {
        DocumentReadyEvent event =
                new DocumentReadyEvent(documentId, CHECKSUM, 3, Instant.now(), "corr-1");

        DocumentEmbeddingResponse first = startUseCase.handleDocumentReady(event);
        DocumentEmbeddingResponse second = startUseCase.handleDocumentReady(event);

        assertThat(second.jobId()).isEqualTo(first.jobId());
    }

    @Test
    void embedsANewVersionOfTheSameDocumentAgain() {
        DocumentEmbeddingResponse first =
                startUseCase.handleDocumentReady(
                        new DocumentReadyEvent(documentId, CHECKSUM, 3, Instant.now()));
        DocumentEmbeddingResponse second =
                startUseCase.handleDocumentReady(
                        new DocumentReadyEvent(documentId, "b".repeat(64), 3, Instant.now()));

        assertThat(second.jobId()).isNotEqualTo(first.jobId());
    }

    @Test
    void embedsASelectedBatchAndDeletesOneChunk() {
        List<EmbeddingResponse> responses =
                batchUseCase.createBatch(
                        new BatchEmbeddingRequest(
                                documentId, List.of(chunks.get(0).id(), chunks.get(1).id()), null));

        assertThat(responses).hasSize(2).allMatch(r -> r.status() == EmbeddingStatus.COMPLETED);

        deleteUseCase.deleteByChunkId(chunks.get(0).id());
        assertThat(
                        searchUseCase
                                .search(new EmbeddingSearchRequest("leave", 5, List.of(documentId)))
                                .matches())
                .hasSize(1);
    }

    @Test
    void chunksCreatedEventEmbedsTheNamedChunks() {
        chunksCreatedUseCase.handle(
                new ChunksCreatedEvent(
                        "ChunksCreated",
                        documentId,
                        List.of(chunks.get(2).id()),
                        3,
                        Instant.now(),
                        null));

        assertThat(queryUseCase.findByChunkId(chunks.get(2).id())).isPresent();
    }

    @Test
    void rejectsABatchWithAnUnknownChunk() {
        BatchEmbeddingRequest request =
                new BatchEmbeddingRequest(documentId, List.of(UUID.randomUUID()), null);

        assertThatThrownBy(() -> batchUseCase.createBatch(request))
                .isInstanceOf(InvalidEmbeddingRequestException.class);
    }

    @Test
    void marksTheJobFailedWhenTheModelFails() {
        doThrow(new EmbeddingGenerationException("model down"))
                .when(generator)
                .embed(anyList(), anyString());

        assertThatThrownBy(() -> startUseCase.start(documentId))
                .isInstanceOf(EmbeddingGenerationException.class);
        assertThat(queryUseCase.getDocumentStatus(documentId).status())
                .isEqualTo(EmbeddingStatus.FAILED);
    }

    @Test
    void unknownChunkIsANotFoundProblem() throws Exception {
        mockMvc.perform(get("/api/v1/embeddings/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Type", PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void invalidSearchIsAValidationProblem() throws Exception {
        mockMvc.perform(
                        post("/api/v1/embeddings/search")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"query\":\"\",\"topK\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void modelFailureIsABadGatewayProblem() throws Exception {
        doThrow(new EmbeddingGenerationException("model down")).when(generator).embed(any(), any());

        mockMvc.perform(post("/api/v1/embeddings/documents/{id}", documentId))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("EMBEDDING_GENERATION_FAILED"));
    }

    @Test
    void documentEndpointsWork() throws Exception {
        mockMvc.perform(post("/api/v1/embeddings/documents/{id}", documentId))
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(get("/api/v1/embeddings/documents/{id}/status", documentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));
        mockMvc.perform(delete("/api/v1/embeddings/{id}", chunks.getFirst().id()))
                .andExpect(status().is2xxSuccessful());
    }
}

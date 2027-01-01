package com.suraj.groundly.embedding.service.impl;

import com.suraj.groundly.embedding.config.EmbeddingProperties;
import com.suraj.groundly.embedding.domain.ChunkEmbedding;
import com.suraj.groundly.embedding.domain.CompletedJob;
import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.domain.EmbeddingVector;
import com.suraj.groundly.embedding.dto.BatchEmbeddingRequest;
import com.suraj.groundly.embedding.dto.ChunkResponse;
import com.suraj.groundly.embedding.dto.CreateEmbeddingRequest;
import com.suraj.groundly.embedding.dto.DocumentEmbeddingResponse;
import com.suraj.groundly.embedding.dto.EmbeddingResponse;
import com.suraj.groundly.embedding.event.ChunksCreatedEvent;
import com.suraj.groundly.embedding.event.DocumentReadyEvent;
import com.suraj.groundly.embedding.mapper.EmbeddingVectorMapper;
import com.suraj.groundly.embedding.metrics.EmbeddingMetrics;
import com.suraj.groundly.embedding.platform.web.CorrelationIds;
import com.suraj.groundly.embedding.port.inbound.CreateBatchEmbeddingsUseCase;
import com.suraj.groundly.embedding.port.inbound.CreateEmbeddingUseCase;
import com.suraj.groundly.embedding.port.inbound.DeleteEmbeddingUseCase;
import com.suraj.groundly.embedding.port.inbound.HandleChunksCreatedEventUseCase;
import com.suraj.groundly.embedding.port.inbound.RemoveDocumentEmbeddingsUseCase;
import com.suraj.groundly.embedding.port.inbound.StartDocumentEmbeddingUseCase;
import com.suraj.groundly.embedding.port.outbound.ChunkClientPort;
import com.suraj.groundly.embedding.port.outbound.EmbeddingGeneratorPort;
import com.suraj.groundly.embedding.port.outbound.EmbeddingJobStorePort;
import com.suraj.groundly.embedding.port.outbound.VectorStorePort;
import com.suraj.groundly.embedding.validation.EmbeddingRequestValidator;
import com.suraj.groundly.embedding.validation.EmbeddingVectorValidator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Fetches chunks, embeds them and stores the vectors. Job bookkeeping lives in the tracker. */
@Service
public class EmbeddingCommandServiceImpl
        implements CreateEmbeddingUseCase,
                CreateBatchEmbeddingsUseCase,
                HandleChunksCreatedEventUseCase,
                DeleteEmbeddingUseCase,
                RemoveDocumentEmbeddingsUseCase,
                StartDocumentEmbeddingUseCase {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingCommandServiceImpl.class);

    private final EmbeddingProperties embeddingProperties;
    private final ChunkClientPort chunkClientPort;
    private final EmbeddingGeneratorPort embeddingGeneratorPort;
    private final VectorStorePort vectorStorePort;
    private final EmbeddingJobStorePort jobStorePort;
    private final EmbeddingJobTracker jobTracker;
    private final EmbeddingRequestValidator requestValidator;
    private final EmbeddingVectorValidator vectorValidator;
    private final EmbeddingVectorMapper vectorMapper;
    private final EmbeddingMetrics metrics;

    @SuppressWarnings("java:S107") // constructor injection of the collaborators this service uses
    public EmbeddingCommandServiceImpl(
            EmbeddingProperties embeddingProperties,
            ChunkClientPort chunkClientPort,
            EmbeddingGeneratorPort embeddingGeneratorPort,
            VectorStorePort vectorStorePort,
            EmbeddingJobStorePort jobStorePort,
            EmbeddingJobTracker jobTracker,
            EmbeddingRequestValidator requestValidator,
            EmbeddingVectorValidator vectorValidator,
            EmbeddingVectorMapper vectorMapper,
            EmbeddingMetrics metrics) {
        this.embeddingProperties = embeddingProperties;
        this.chunkClientPort = chunkClientPort;
        this.embeddingGeneratorPort = embeddingGeneratorPort;
        this.vectorStorePort = vectorStorePort;
        this.jobStorePort = jobStorePort;
        this.jobTracker = jobTracker;
        this.requestValidator = requestValidator;
        this.vectorValidator = vectorValidator;
        this.vectorMapper = vectorMapper;
        this.metrics = metrics;
    }

    @Override
    public EmbeddingResponse create(CreateEmbeddingRequest request) {
        return createBatch(
                        new BatchEmbeddingRequest(
                                request.documentId(),
                                List.of(request.chunkId()),
                                request.embeddingModel()))
                .getFirst();
    }

    @Override
    public List<EmbeddingResponse> createBatch(BatchEmbeddingRequest request) {
        requestValidator.validateBatchRequest(request);
        String model = resolveModel(request.embeddingModel());
        List<ChunkResponse> chunks =
                metrics.recordChunkFetch(
                        () ->
                                chunkClientPort.fetchChunks(
                                        request.documentId(), request.chunkIds()));
        requestValidator.validateFetchedChunks(request, chunks);
        return processChunks(request.documentId(), chunks, model, null, false).responses();
    }

    @Override
    public DocumentEmbeddingResponse start(UUID documentId) {
        return embedDocument(documentId, null);
    }

    /**
     * Embeds a document once per version. SQS can deliver the same message twice, so a document
     * whose latest job is already READY for the same checksum and model is skipped.
     */
    @Override
    public DocumentEmbeddingResponse handleDocumentReady(DocumentReadyEvent event) {
        Optional<DocumentEmbeddingResponse> done = alreadyEmbedded(event);
        if (done.isPresent()) {
            UUID documentId = event.documentId();
            log.info(
                    "Document already embedded for this version, skipping: documentId={}",
                    documentId);
            return done.get();
        }
        return embedDocument(event.documentId(), event.checksum());
    }

    private Optional<DocumentEmbeddingResponse> alreadyEmbedded(DocumentReadyEvent event) {
        if (event.checksum() == null || event.checksum().isBlank()) {
            return Optional.empty();
        }
        String model = resolveModel(null);
        return jobStorePort
                .findLatestByDocumentId(event.documentId())
                .filter(job -> job.status() == EmbeddingStatus.READY)
                .filter(job -> event.checksum().equals(job.documentChecksum()))
                .filter(job -> model.equals(job.embeddingModel()));
    }

    private DocumentEmbeddingResponse embedDocument(UUID documentId, String documentChecksum) {
        String model = resolveModel(null);
        List<ChunkResponse> chunks =
                metrics.recordChunkFetch(() -> chunkClientPort.fetchAllChunks(documentId));
        requestValidator.validateFetchedChunks(
                new BatchEmbeddingRequest(
                        documentId, chunks.stream().map(ChunkResponse::id).toList(), model),
                chunks);
        ProcessingResult result = processChunks(documentId, chunks, model, documentChecksum, true);
        return new DocumentEmbeddingResponse(
                result.jobId(),
                documentId,
                result.responses().size(),
                documentChecksum,
                model,
                embeddingProperties.dimension(),
                EmbeddingStatus.READY,
                Instant.now());
    }

    /**
     * Embeds the chunks and stores their vectors.
     *
     * <p>Runs without a surrounding database transaction on purpose: it calls the document service,
     * the model and OpenSearch, which can take minutes, and the job and failure records it writes
     * must be kept even when a later step fails.
     *
     * @param replaceExisting when true, the document's existing vectors for this model are deleted
     *     after the new embeddings were generated, so a failed run never leaves the document
     *     without vectors.
     */
    private ProcessingResult processChunks(
            UUID documentId,
            List<ChunkResponse> chunks,
            String model,
            String documentChecksum,
            boolean replaceExisting) {
        String correlationId = CorrelationIds.currentOrNew();
        UUID jobId =
                jobTracker.start(documentId, chunks.size(), model, documentChecksum, correlationId);
        try {
            List<float[]> embeddings =
                    metrics.recordOllama(
                            () ->
                                    embeddingGeneratorPort.embed(
                                            chunks.stream().map(ChunkResponse::content).toList(),
                                            model));
            vectorValidator.validateEmbeddingResult(
                    chunks.size(), embeddings, embeddingProperties.dimension());
            int dimension = embeddingProperties.dimension();
            List<EmbeddingVector> vectors = new ArrayList<>(chunks.size());
            List<EmbeddingResponse> responses = new ArrayList<>(chunks.size());
            List<UUID> embeddingIds = new ArrayList<>(chunks.size());
            for (int i = 0; i < chunks.size(); i++) {
                ChunkResponse chunk = chunks.get(i);
                UUID embeddingId = UUID.randomUUID();
                embeddingIds.add(embeddingId);
                vectors.add(
                        vectorMapper.toVector(
                                chunk,
                                embeddings.get(i),
                                embeddingId,
                                model,
                                dimension,
                                documentChecksum));
                jobStorePort.markChunk(
                        new ChunkEmbedding(
                                jobId,
                                chunk.documentId(),
                                chunk.id(),
                                embeddingId,
                                model,
                                dimension,
                                chunk.checksum(),
                                EmbeddingStatus.COMPLETED));
                responses.add(
                        new EmbeddingResponse(
                                jobId,
                                chunk.documentId(),
                                chunk.id(),
                                embeddingId,
                                model,
                                dimension,
                                EmbeddingStatus.COMPLETED,
                                Instant.now()));
            }
            if (replaceExisting) {
                vectorStorePort.deleteByDocumentIdAndModel(documentId, model);
            }
            metrics.recordVectorWrite(() -> vectorStorePort.upsertAll(vectors));
            jobTracker.succeed(
                    new CompletedJob(
                            jobId,
                            documentId,
                            embeddingIds,
                            chunks.stream().map(ChunkResponse::id).toList(),
                            model,
                            dimension,
                            correlationId));
            return new ProcessingResult(jobId, responses);
        } catch (RuntimeException exception) {
            jobTracker.fail(jobId, documentId, chunks.size(), exception, correlationId);
            throw exception;
        }
    }

    @Override
    public void handle(ChunksCreatedEvent event) {
        createBatch(new BatchEmbeddingRequest(event.documentId(), event.chunkIds(), null));
    }

    @Override
    public void deleteByChunkId(UUID chunkId) {
        vectorStorePort.deleteByChunkId(chunkId);
    }

    /** Vectors go first, so a failure part way never leaves a document searchable. */
    @Override
    public void removeDocument(UUID documentId) {
        vectorStorePort.deleteByDocumentId(documentId);
        jobStorePort.deleteByDocumentId(documentId);
        log.info("Removed the embeddings of a deleted document documentId={}", documentId);
    }

    private String resolveModel(String requestedModel) {
        return requestedModel == null || requestedModel.isBlank()
                ? embeddingProperties.model()
                : requestedModel;
    }

    private record ProcessingResult(UUID jobId, List<EmbeddingResponse> responses) {}
}

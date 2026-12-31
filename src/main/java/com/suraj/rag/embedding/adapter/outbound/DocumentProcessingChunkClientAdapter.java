package com.suraj.rag.embedding.adapter.outbound;

import com.suraj.rag.embedding.config.DocumentServiceProperties;
import com.suraj.rag.embedding.config.ResilienceNames;
import com.suraj.rag.embedding.dto.ChunkResponse;
import com.suraj.rag.embedding.dto.DocumentResponse;
import com.suraj.rag.embedding.dto.PageResponse;
import com.suraj.rag.embedding.exception.ChunkFetchException;
import com.suraj.rag.embedding.platform.aop.Monitored;
import com.suraj.rag.embedding.port.outbound.ChunkClientPort;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@Component
@Monitored
@CircuitBreaker(name = ResilienceNames.PROCESSING_SERVICE)
@ConditionalOnProperty(prefix = "chunk-client", name = "mode", havingValue = "document-service")
public class DocumentProcessingChunkClientAdapter implements ChunkClientPort {

    private static final String DOCUMENT_PATH = "/documents/{documentId}";
    private static final String CHUNK_PAGE_PATH =
            "/documents/{documentId}/chunks?page={page}&size={size}";

    private static final ParameterizedTypeReference<PageResponse<ChunkResponse>> CHUNK_PAGE_TYPE =
            new ParameterizedTypeReference<>() {};

    private final RestTemplate documentServiceRestTemplate;
    private final DocumentServiceProperties properties;

    public DocumentProcessingChunkClientAdapter(
            RestTemplate documentServiceRestTemplate, DocumentServiceProperties properties) {
        this.documentServiceRestTemplate = documentServiceRestTemplate;
        this.properties = properties;
    }

    @Override
    @Retry(name = ResilienceNames.PROCESSING_SERVICE)
    public List<ChunkResponse> fetchChunks(UUID documentId, List<UUID> chunkIds) {
        return fetchAllChunks(documentId).stream()
                .filter(chunk -> chunkIds.contains(chunk.id()))
                .toList();
    }

    @Override
    @Retry(name = ResilienceNames.PROCESSING_SERVICE)
    public List<ChunkResponse> fetchAllChunks(UUID documentId) {
        fetchDocumentMetadata(documentId);
        List<ChunkResponse> chunks = new ArrayList<>();
        int page = 0;
        boolean last = false;
        while (!last) {
            PageResponse<ChunkResponse> response = fetchChunkPage(documentId, page);
            chunks.addAll(response.content());
            last = response.last();
            page++;
        }
        return chunks.stream()
                .sorted((left, right) -> Integer.compare(left.chunkOrder(), right.chunkOrder()))
                .toList();
    }

    private DocumentResponse fetchDocumentMetadata(UUID documentId) {
        try {
            return documentServiceRestTemplate.getForObject(
                    DOCUMENT_PATH, DocumentResponse.class, documentId);
        } catch (RestClientException exception) {
            throw new ChunkFetchException(
                    "Failed to fetch document metadata from Document Processing Service",
                    exception);
        }
    }

    private PageResponse<ChunkResponse> fetchChunkPage(UUID documentId, int page) {
        try {
            ResponseEntity<PageResponse<ChunkResponse>> response =
                    documentServiceRestTemplate.exchange(
                            CHUNK_PAGE_PATH,
                            HttpMethod.GET,
                            null,
                            CHUNK_PAGE_TYPE,
                            documentId,
                            page,
                            properties.pageSize());
            PageResponse<ChunkResponse> body = response.getBody();
            if (body == null) {
                throw new ChunkFetchException(
                        "Document Processing Service returned an empty chunk page");
            }
            return body;
        } catch (RestClientException exception) {
            throw new ChunkFetchException(
                    "Failed to fetch document chunks from Document Processing Service", exception);
        }
    }
}

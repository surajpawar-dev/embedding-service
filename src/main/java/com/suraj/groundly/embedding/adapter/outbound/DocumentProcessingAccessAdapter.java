package com.suraj.groundly.embedding.adapter.outbound;

import com.suraj.groundly.embedding.config.DocumentServiceProperties;
import com.suraj.groundly.embedding.dto.ReadableDocuments;
import com.suraj.groundly.embedding.platform.aop.Monitored;
import com.suraj.groundly.embedding.port.outbound.DocumentAccessPort;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/**
 * Asks the processing service which documents a person may read, sending the person's own token so
 * the answer covers their documents and those shared with them, and nothing else.
 */
@Slf4j
@Component
@Monitored
@ConditionalOnProperty(prefix = "chunk-client", name = "mode", havingValue = "document-service")
public class DocumentProcessingAccessAdapter implements DocumentAccessPort {

    private final RestTemplate restTemplate;
    private final DocumentServiceProperties properties;

    public DocumentProcessingAccessAdapter(
            @Qualifier("documentAccessRestTemplate") RestTemplate restTemplate,
            DocumentServiceProperties properties) {
        this.restTemplate = restTemplate;
        this.properties = properties;
    }

    @Override
    public List<UUID> readableDocuments(List<UUID> documentIds, String personToken) {
        if (documentIds.isEmpty()) {
            return List.of();
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(personToken);
        try {
            ReadableDocuments answer =
                    restTemplate.postForObject(
                            properties.readablePath(),
                            new HttpEntity<>(new ReadableDocuments(documentIds), headers),
                            ReadableDocuments.class);
            return answer == null ? List.of() : answer.documentIds();
        } catch (RestClientException exception) {
            // Searching only the caller's own documents is the safe answer when this fails.
            log.warn("Could not check shared documents: {}", exception.getMessage());
            return List.of();
        }
    }
}

package com.suraj.groundly.embedding.adapter.outbound;

import com.suraj.groundly.embedding.port.outbound.DocumentAccessPort;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Without the processing service nothing is shared, so a search keeps to the caller's own. */
@Component
@ConditionalOnProperty(prefix = "chunk-client", name = "mode", havingValue = "local")
public class LocalDocumentAccessAdapter implements DocumentAccessPort {

    @Override
    public List<UUID> readableDocuments(List<UUID> documentIds, String personToken) {
        return List.of();
    }
}

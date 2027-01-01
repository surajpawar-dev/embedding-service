package com.suraj.groundly.embedding.port.outbound;

import com.suraj.groundly.embedding.dto.ChunkResponse;
import java.util.List;
import java.util.UUID;

public interface ChunkClientPort {
    List<ChunkResponse> fetchChunks(UUID documentId, List<UUID> chunkIds);

    List<ChunkResponse> fetchAllChunks(UUID documentId);
}

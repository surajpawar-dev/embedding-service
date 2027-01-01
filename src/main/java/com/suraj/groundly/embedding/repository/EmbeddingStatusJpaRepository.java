package com.suraj.groundly.embedding.repository;

import com.suraj.groundly.embedding.domain.EmbeddingStatus;
import com.suraj.groundly.embedding.entity.EmbeddingStatusEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmbeddingStatusJpaRepository extends JpaRepository<EmbeddingStatusEntity, UUID> {
    Optional<EmbeddingStatusEntity> findFirstByChunkId(UUID chunkId);

    Optional<EmbeddingStatusEntity> findFirstByChunkIdAndEmbeddingModelAndChecksum(
            UUID chunkId, String embeddingModel, String checksum);

    long countByDocumentId(UUID documentId);

    long countByDocumentIdAndStatus(UUID documentId, EmbeddingStatus status);

    @Modifying
    @Query("delete from EmbeddingStatusEntity s where s.documentId = :documentId")
    int deleteByDocumentId(@Param("documentId") UUID documentId);
}

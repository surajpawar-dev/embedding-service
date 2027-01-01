package com.suraj.groundly.embedding.repository;

import com.suraj.groundly.embedding.entity.EmbeddingJobEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmbeddingJobJpaRepository extends JpaRepository<EmbeddingJobEntity, UUID> {
    Optional<EmbeddingJobEntity> findFirstByDocumentIdOrderByCreatedAtDesc(UUID documentId);

    /** Deletes in one statement; the database cascades remove the job's chunk records. */
    @Modifying
    @Query("delete from EmbeddingJobEntity j where j.documentId = :documentId")
    int deleteByDocumentId(@Param("documentId") UUID documentId);
}

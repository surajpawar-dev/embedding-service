package com.suraj.groundly.embedding.repository;

import com.suraj.groundly.embedding.entity.EmbeddingAuditEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmbeddingAuditJpaRepository extends JpaRepository<EmbeddingAuditEntity, UUID> {}

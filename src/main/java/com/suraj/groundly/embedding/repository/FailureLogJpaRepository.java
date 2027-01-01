package com.suraj.groundly.embedding.repository;

import com.suraj.groundly.embedding.entity.FailureLogEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FailureLogJpaRepository extends JpaRepository<FailureLogEntity, UUID> {}

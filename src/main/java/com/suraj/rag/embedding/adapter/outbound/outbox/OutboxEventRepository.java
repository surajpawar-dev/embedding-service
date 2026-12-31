package com.suraj.rag.embedding.adapter.outbound.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, UUID> {

    /**
     * Locks the next due events. Rows another instance has locked are skipped, so several instances
     * can run the relay without sending an event twice.
     */
    @Query(
            value =
                    "SELECT * FROM outbox_events WHERE status = 'PENDING' AND next_attempt_at <= :now"
                            + " ORDER BY created_at LIMIT :limit FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<OutboxEventEntity> lockDue(@Param("now") Instant now, @Param("limit") int limit);

    long countByStatus(OutboxStatus status);

    @Modifying
    @Query("DELETE FROM OutboxEventEntity e WHERE e.status = :status AND e.sentAt < :before")
    int deleteSentBefore(@Param("status") OutboxStatus status, @Param("before") Instant before);
}

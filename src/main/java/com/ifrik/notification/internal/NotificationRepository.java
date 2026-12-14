package com.ifrik.notification.internal;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface NotificationRepository extends JpaRepository<Notification, UUID> {

    Page<Notification> findByRecipientUserId(UUID recipientUserId, Pageable pageable);

    Page<Notification> findByRecipientUserIdAndReadAtIsNull(UUID recipientUserId, Pageable pageable);

    Optional<Notification> findByIdAndRecipientUserId(UUID id, UUID recipientUserId);

    long countByRecipientUserIdAndReadAtIsNull(UUID recipientUserId);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.recipientUserId = :recipient and n.readAt is null")
    int markAllRead(@Param("recipient") UUID recipient, @Param("now") Instant now);

    /**
     * Insertion idempotente : un événement relivré (même eventId) ne crée pas de seconde notification (AC-17).
     * Renvoie 1 si la ligne est créée, 0 si elle existait déjà.
     */
    @Modifying
    @Query(value = """
            insert into notification (id, recipient_user_id, type, params, event_id, read_at, created_at)
            values (:id, :recipient, :type, cast(:params as jsonb), :eventId, null, :createdAt)
            on conflict (event_id, recipient_user_id) do nothing
            """, nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id, @Param("recipient") UUID recipient, @Param("type") String type,
            @Param("params") String params, @Param("eventId") UUID eventId, @Param("createdAt") Instant createdAt);
}

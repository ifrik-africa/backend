package com.ifrik.notification.internal;

import com.ifrik.notification.NotificationType;
import com.ifrik.notification.NotificationView;
import com.ifrik.shared.persistence.BaseEntity;
import com.ifrik.shared.persistence.JsonMapConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;

/** Notification in-app. Créée par une insertion « sans doublon » (voir {@link NotificationRepository}). */
@Entity
@Table(name = "notification")
class Notification extends BaseEntity {

    @Column(name = "recipient_user_id", nullable = false, updatable = false)
    private UUID recipientUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 50)
    private NotificationType type;

    @Convert(converter = JsonMapConverter.class)
    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "params", nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, Object> params = new LinkedHashMap<>();

    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Notification() {
    }

    void markRead(Instant when) {
        if (readAt == null) {
            readAt = when;
        }
    }

    NotificationView toView() {
        return new NotificationView(getId(), type, new LinkedHashMap<>(params), readAt != null, readAt, createdAt);
    }
}

package com.ifrik.notification;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Une notification : type, paramètres (référence du transfert, motif…), lue ou non. */
public record NotificationView(UUID id, NotificationType type, Map<String, Object> params, boolean read,
        Instant readAt, Instant createdAt) {
}

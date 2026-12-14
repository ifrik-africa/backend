package com.ifrik.notification.internal;

import com.ifrik.notification.NotificationType;
import com.ifrik.notification.NotificationView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.persistence.JsonMapConverter;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class NotificationService {

    private static final JsonMapConverter JSON = new JsonMapConverter();

    private final NotificationRepository notifications;
    private final Clock clock;

    NotificationService(NotificationRepository notifications, Clock clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    /** Appelé par les écouteurs, dans leur propre transaction. */
    @Transactional
    public boolean notify(UUID eventId, UUID recipient, NotificationType type, Map<String, Object> params) {
        return notifications.insertIfAbsent(UUID.randomUUID(), recipient, type.name(),
                JSON.convertToDatabaseColumn(params), eventId, clock.instant()) == 1;
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationView> list(Actor actor, boolean unreadOnly, Pageable pageable) {
        var page = unreadOnly
                ? notifications.findByRecipientUserIdAndReadAtIsNull(actor.userId(), pageable)
                : notifications.findByRecipientUserId(actor.userId(), pageable);
        return PageResponse.of(page, Notification::toView);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Actor actor) {
        return notifications.countByRecipientUserIdAndReadAtIsNull(actor.userId());
    }

    /** La notification d'un autre utilisateur répond 404. */
    @Transactional
    public NotificationView markRead(Actor actor, UUID id) {
        Notification n = notifications.findByIdAndRecipientUserId(id, actor.userId())
                .orElseThrow(() -> ApiException.notFound("Notification introuvable."));
        n.markRead(clock.instant());
        return n.toView();
    }

    @Transactional
    public int markAllRead(Actor actor) {
        return notifications.markAllRead(actor.userId(), clock.instant());
    }
}

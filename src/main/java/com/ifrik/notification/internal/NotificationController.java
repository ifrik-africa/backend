package com.ifrik.notification.internal;

import com.ifrik.notification.NotificationView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Pagination;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Notifications de l'utilisateur connecté (badge et liste de l'écran C03). */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications")
class NotificationController {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"));

    private final NotificationService notifications;

    NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    @Operation(summary = "Mes notifications, les plus récentes d'abord ; unreadOnly=true pour les non lues")
    PageResponse<NotificationView> list(Actor actor, @RequestParam(defaultValue = "false") boolean unreadOnly,
            Pageable pageable) {
        return notifications.list(actor, unreadOnly, Pagination.sanitize(pageable, Set.of("createdAt"), NEWEST_FIRST));
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Nombre de notifications non lues (badge)")
    Map<String, Long> unreadCount(Actor actor) {
        return Map.of("count", notifications.unreadCount(actor));
    }

    @PostMapping("/{id}/read")
    @Operation(summary = "Marquer une notification comme lue")
    NotificationView markRead(Actor actor, @PathVariable UUID id) {
        return notifications.markRead(actor, id);
    }

    @PostMapping("/read-all")
    @Operation(summary = "Tout marquer comme lu")
    Map<String, Integer> markAllRead(Actor actor) {
        return Map.of("updated", notifications.markAllRead(actor));
    }
}

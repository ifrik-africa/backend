package com.ifrik.notification.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.ifrik.notification.NotificationType;
import com.ifrik.support.Api.Session;
import com.ifrik.support.IntegrationTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** AC-17 : un événement livré deux fois (même eventId) ne crée qu'une notification. */
class NotificationDeduplicationTest extends IntegrationTest {

    @Autowired
    NotificationService notifications;

    @Test
    void redeliveredEventCreatesASingleNotification() {
        Session client = api.registerClient("CM");
        UUID recipient = UUID.fromString(client.userId());
        UUID eventId = UUID.randomUUID();

        assertThat(notifications.notify(eventId, recipient, NotificationType.TRANSFER_PAID, Map.of("reference", "X")))
                .isTrue();
        assertThat(notifications.notify(eventId, recipient, NotificationType.TRANSFER_PAID, Map.of("reference", "X")))
                .isFalse();
        assertThat(database.count("select count(*) from notification where event_id = ?", eventId)).isEqualTo(1);
        assertThat(api.get("/notifications/unread-count", client.accessToken(), 200).get("count").asLong())
                .isEqualTo(1);
    }
}

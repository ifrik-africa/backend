package com.ifrik.collection;

import java.util.Map;
import java.util.UUID;

/** Point ou compte de collecte fictif. {@code demo} est toujours vrai et {@code demoNotice} toujours présent. */
public record CollectionPointView(UUID id, String country, CollectionChannel channel, String label,
        Map<String, Object> details, Availability availability, int displayOrder, boolean demo, String demoNotice,
        Long version) {
}

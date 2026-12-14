package com.ifrik.collection;

import java.util.Map;

public record CollectionPointCommand(String country, CollectionChannel channel, String label,
        Map<String, Object> details, Availability availability, Integer displayOrder) {
}

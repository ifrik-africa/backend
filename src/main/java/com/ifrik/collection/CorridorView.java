package com.ifrik.collection;

import java.util.UUID;

public record CorridorView(UUID id, String originCountry, String destinationCountry, int feeRateBp, boolean active,
        Long version) {
}

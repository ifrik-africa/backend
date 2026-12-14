package com.ifrik.collection;

import java.util.UUID;

public record PayoutPointView(UUID id, String country, String name, String city, String address, boolean active) {
}

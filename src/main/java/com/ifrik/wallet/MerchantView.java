package com.ifrik.wallet;

import java.util.UUID;

/** Les paiements au code {@code code} arrivent sur le portefeuille de {@code ownerUserId}. */
public record MerchantView(UUID id, String code, String name, String country, UUID ownerUserId, boolean active,
        Long version) {
}

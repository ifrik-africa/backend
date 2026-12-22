package com.ifrik.wallet;

import java.time.Instant;
import java.util.UUID;

public record WalletView(UUID userId, String holderName, String phone, String country, WalletStatus status,
        PinStatus pinStatus, long balanceXaf, Instant createdAt, Long version) {
}

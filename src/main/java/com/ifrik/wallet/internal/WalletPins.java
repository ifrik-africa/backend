package com.ifrik.wallet.internal;

import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.wallet.PinStatus;
import com.ifrik.wallet.WalletNotice;
import com.ifrik.wallet.WalletStatus;
import java.time.Clock;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Code PIN à 5 chiffres, haché. Trois erreurs le bloquent jusqu'à une réinitialisation par IFRIK. */
@Component
class WalletPins {

    private final WalletRepository wallets;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    WalletPins(WalletRepository wallets, ApplicationEventPublisher events, Clock clock) {
        this.wallets = wallets;
        this.events = events;
        this.clock = clock;
    }

    /** Refuse les codes évidents : chiffres identiques ou qui se suivent. */
    String hash(String pin) {
        if (pin == null || !pin.matches("\\d{5}")) {
            throw ApiException.validation("pin", "Le code PIN doit contenir 5 chiffres.");
        }
        if (pin.chars().distinct().count() == 1 || "0123456789".contains(pin) || "9876543210".contains(pin)) {
            throw ApiException.validation("pin", "Ce code PIN est trop facile à deviner.");
        }
        return encoder.encode(pin);
    }

    /** À appeler avant la transaction de paiement, pour qu'une erreur reste comptée même si tout est annulé. */
    @Transactional(noRollbackFor = ApiException.class)
    public void check(UUID userId, String pin) {
        Wallet wallet = wallets.lockByUserId(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.WALLET_NOT_ACTIVATED));
        if (wallet.getStatus() == WalletStatus.SUSPENDED) {
            throw new ApiException(ErrorCode.WALLET_SUSPENDED);
        }
        switch (wallet.pinStatus()) {
            case TO_CHOOSE -> throw new ApiException(ErrorCode.PIN_NOT_SET);
            case BLOCKED -> throw new ApiException(ErrorCode.PIN_BLOCKED);
            case SET -> {
                if (pin != null && encoder.matches(pin, wallet.getPinHash())) {
                    wallet.pinSucceeded();
                    return;
                }
                wallet.pinFailed();
                if (wallet.pinStatus() == PinStatus.BLOCKED) {
                    events.publishEvent(new WalletNotice(UUID.randomUUID(), userId, WalletNotice.Kind.PIN_BLOCKED,
                            null, null, null, clock.instant()));
                    throw new ApiException(ErrorCode.PIN_BLOCKED);
                }
                throw new ApiException(ErrorCode.INVALID_PIN).with("attemptsLeft",
                        Wallet.MAX_PIN_ATTEMPTS - wallet.getPinAttempts());
            }
        }
    }
}

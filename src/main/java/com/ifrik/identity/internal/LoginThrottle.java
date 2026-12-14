package com.ifrik.identity.internal;

import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Limitation des tentatives de connexion par adresse IP et par compte, en mémoire (une seule instance).
 * Après les essais gratuits, chaque échec double le délai d'attente, jusqu'à un plafond.
 * Il n'y a jamais de verrouillage : un compte ne peut pas être bloqué durablement par un tiers (ADR 0001).
 */
@Component
class LoginThrottle {

    private record Counter(int failures, Instant lastFailure, Instant blockedUntil) {
    }

    private final SecurityProperties.LoginThrottle settings;
    private final Clock clock;
    private final Map<String, Counter> byAccount = new ConcurrentHashMap<>();
    private final Map<String, Counter> byIp = new ConcurrentHashMap<>();

    LoginThrottle(SecurityProperties properties, Clock clock) {
        this.settings = properties.loginThrottle();
        this.clock = clock;
    }

    void checkAllowed(String ip, String account) {
        Instant now = clock.instant();
        long wait = Math.max(remainingSeconds(byAccount.get(account), now), remainingSeconds(byIp.get(ip), now));
        if (wait > 0) {
            throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS,
                    "Trop de tentatives. Réessayez dans " + wait + " seconde" + (wait > 1 ? "s" : "") + ".")
                    .with("retryAfterSeconds", wait);
        }
    }

    void recordFailure(String ip, String account) {
        Instant now = clock.instant();
        byAccount.compute(account, (k, c) -> next(c, now, settings.freeAttemptsPerAccount()));
        byIp.compute(ip, (k, c) -> next(c, now, settings.freeAttemptsPerIp()));
    }

    void recordSuccess(String account) {
        byAccount.remove(account);
    }

    void clear() {
        byAccount.clear();
        byIp.clear();
    }

    @Scheduled(fixedDelayString = "PT10M")
    void forgetStaleEntries() {
        Instant now = clock.instant();
        byAccount.values().removeIf(c -> isStale(c, now));
        byIp.values().removeIf(c -> isStale(c, now));
    }

    private Counter next(Counter current, Instant now, int freeAttempts) {
        int failures = current == null || isStale(current, now) ? 1 : current.failures() + 1;
        Instant blockedUntil = null;
        if (failures > freeAttempts) {
            int exponent = Math.min(failures - freeAttempts - 1, 20);
            Duration delay = settings.baseDelay().multipliedBy(1L << exponent);
            if (delay.compareTo(settings.maxDelay()) > 0) {
                delay = settings.maxDelay();
            }
            blockedUntil = now.plus(delay);
        }
        return new Counter(failures, now, blockedUntil);
    }

    private boolean isStale(Counter c, Instant now) {
        return c.lastFailure().plus(settings.forgetAfter()).isBefore(now);
    }

    private static long remainingSeconds(Counter c, Instant now) {
        if (c == null || c.blockedUntil() == null || !c.blockedUntil().isAfter(now)) {
            return 0;
        }
        long millis = Duration.between(now, c.blockedUntil()).toMillis();
        return Math.max(1, (millis + 999) / 1000);
    }
}

package com.ifrik.shared;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Les dates métier (âge, expiration, date de dépôt) sont évaluées dans le fuseau Africa/Douala (ADR 0002). */
public final class BusinessTime {

    public static final ZoneId ZONE = ZoneId.of("Africa/Douala");

    private BusinessTime() {
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(ZONE));
    }

    public static LocalDate dateOf(Instant instant) {
        return instant.atZone(ZONE).toLocalDate();
    }

    public static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(ZONE).toInstant();
    }
}

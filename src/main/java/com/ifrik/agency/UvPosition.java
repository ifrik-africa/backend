package com.ifrik.agency;

/** Où sont les UV émis par IFRIK. {@code inCirculationXaf} : ce qu'IFRIK doit au réseau et aux clients. */
public record UvPosition(long inCirculationXaf, long agenciesXaf, long commissionsXaf, long walletsXaf,
        long ifrikFeesXaf, long taxesXaf) {
}

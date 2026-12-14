package com.ifrik.transfer;

/** Résultat d'une création idempotente : {@code created} est faux quand une requête identique a déjà abouti. */
public record CreationResult<T>(T value, boolean created) {
}

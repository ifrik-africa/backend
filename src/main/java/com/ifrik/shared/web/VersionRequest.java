package com.ifrik.shared.web;

import jakarta.validation.constraints.NotNull;

/** Corps d'une action de changement de statut : la version lue par l'appelant est obligatoire. */
public record VersionRequest(@NotNull Long version) {
}

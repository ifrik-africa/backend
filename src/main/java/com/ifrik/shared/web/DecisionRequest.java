package com.ifrik.shared.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Décision avec motif (obligatoire ou non selon l'action) et version lue par l'appelant. */
public record DecisionRequest(@NotNull Long version, @Size(max = 1000) String reason) {
}

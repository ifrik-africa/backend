package com.ifrik.transfer;

import java.time.Instant;
import java.util.UUID;

/** Note interne d'un opérateur sur un transfert (jamais visible du client). */
public record CommentView(long id, UUID authorUserId, String authorName, String text, Instant createdAt) {
}

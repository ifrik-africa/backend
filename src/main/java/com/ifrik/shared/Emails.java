package com.ifrik.shared;

import java.util.Locale;

/** E-mails comparés sans tenir compte de la casse : stockés en minuscules. */
public final class Emails {

    private Emails() {
    }

    public static String normalize(String raw) {
        return raw == null ? null : raw.strip().toLowerCase(Locale.ROOT);
    }
}

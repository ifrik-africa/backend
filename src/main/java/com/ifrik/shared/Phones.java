package com.ifrik.shared;

import java.util.regex.Pattern;

/** Téléphones au format international E.164 (par exemple +23566000000). */
public final class Phones {

    private static final Pattern E164 = Pattern.compile("^\\+[1-9]\\d{7,14}$");

    private Phones() {
    }

    /** Retire espaces, points, tirets et parenthèses ; « 00 » en tête devient « + ». */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.replaceAll("[\\s.\\-()]", "");
        if (s.startsWith("00")) {
            s = "+" + s.substring(2);
        }
        return s;
    }

    public static boolean isValid(String normalized) {
        return normalized != null && E164.matcher(normalized).matches();
    }
}

package com.ifrik.shared;

import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Forme normalisée d'une requête, pour calculer l'empreinte d'idempotence :
 * les clés des maps sont triées, les valeurs nulles et vides sont distinguées.
 */
public final class Canonical {

    private Canonical() {
    }

    public static String of(Object... parts) {
        StringBuilder sb = new StringBuilder();
        for (Object part : parts) {
            append(sb, part);
            sb.append('\u001F');
        }
        return sb.toString();
    }

    private static void append(StringBuilder sb, Object value) {
        switch (value) {
            case null -> sb.append("␀");
            case Map<?, ?> map -> {
                Map<String, Object> sorted = new TreeMap<>();
                map.forEach((k, v) -> sorted.put(String.valueOf(k), v));
                sb.append('{');
                sorted.forEach((k, v) -> {
                    sb.append(k).append('=');
                    append(sb, v);
                    sb.append(';');
                });
                sb.append('}');
            }
            case Collection<?> list -> sb.append(list.stream().map(Canonical::of).collect(Collectors.joining(",", "[", "]")));
            default -> sb.append(value);
        }
    }
}

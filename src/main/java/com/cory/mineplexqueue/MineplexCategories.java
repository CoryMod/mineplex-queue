package com.cory.mineplexqueue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class MineplexCategories {
    private static final Map<String, String> SHORTCUT_OVERRIDES = new LinkedHashMap<>();

    static {
        SHORTCUT_OVERRIDES.put("Mixed Arcade", "MIN");
        SHORTCUT_OVERRIDES.put("Cake Wars", "CW");
        SHORTCUT_OVERRIDES.put("Super Smash Mobs", "SSM");
        SHORTCUT_OVERRIDES.put("The Bridges", "BR");
        SHORTCUT_OVERRIDES.put("Nano Games", "NANO");
        SHORTCUT_OVERRIDES.put("Champions", "CH");
        SHORTCUT_OVERRIDES.put("Turf Wars", "TF");
        SHORTCUT_OVERRIDES.put("Super Paintball", "PB");
        SHORTCUT_OVERRIDES.put("Speed Builders", "SB");
        SHORTCUT_OVERRIDES.put("Minestrike", "MS");
    }

    private MineplexCategories() {
    }

    static String shortcutPrefix(String category) {
        for (Map.Entry<String, String> entry : SHORTCUT_OVERRIDES.entrySet()) {
            if (sameCategory(entry.getKey(), category)) {
                return entry.getValue();
            }
        }
        return acronym(category);
    }

    static List<String> knownCategories() {
        return List.copyOf(SHORTCUT_OVERRIDES.keySet());
    }

    static List<String> knownJoinPrefixes() {
        return SHORTCUT_OVERRIDES.values().stream().distinct().toList();
    }

    static String cleanJoinPrefix(String value) {
        String cleaned = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (cleaned.startsWith("/SV ")) {
            cleaned = cleaned.substring(4).trim();
        }
        if (cleaned.endsWith("-#")) {
            cleaned = cleaned.substring(0, cleaned.length() - 2);
        }
        if (cleaned.endsWith("-")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        return cleaned.replaceAll("[^A-Z0-9]", "");
    }

    static boolean sameCategory(String first, String second) {
        String normalizedFirst = normalize(first);
        String normalizedSecond = normalize(second);
        return normalizedFirst.equals(normalizedSecond)
                || stripLeadingThe(normalizedFirst).equals(stripLeadingThe(normalizedSecond));
    }

    static String normalize(String value) {
        return value == null
                ? ""
                : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static String stripLeadingThe(String value) {
        return value.startsWith("the ") ? value.substring(4) : value;
    }

    private static String acronym(String category) {
        String normalized = normalize(category);
        if (normalized.isBlank()) {
            return "MIN";
        }

        StringBuilder builder = new StringBuilder();
        for (String part : normalized.split("\\s+")) {
            if (!part.equals("the") && !part.isBlank()) {
                builder.append(Character.toUpperCase(part.charAt(0)));
            }
        }
        return builder.isEmpty() ? "MIN" : builder.toString();
    }
}

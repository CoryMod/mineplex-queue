package com.cory.mineplexqueue;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class GameEntryParser {
    private static final Pattern SERVER_PATTERN = Pattern.compile("(.+?)\\s+Server\\s+(\\d+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAYERS_PATTERN = Pattern.compile("(\\d+)\\s*/\\s*(\\d+)");

    private GameEntryParser() {
    }

    static Optional<GameEntry> parse(String category, int slotId, List<String> tooltipLines) {
        if (tooltipLines.isEmpty()) {
            return Optional.empty();
        }

        String title = clean(tooltipLines.getFirst());
        Matcher serverMatcher = SERVER_PATTERN.matcher(title);
        if (!serverMatcher.find()) {
            return Optional.empty();
        }

        String serverCategory = clean(serverMatcher.group(1));
        if (!MineplexCategories.sameCategory(category, serverCategory)) {
            return Optional.empty();
        }

        int serverNumber = Integer.parseInt(serverMatcher.group(2));
        int players = -1;
        int maxPlayers = -1;
        String platform = "";
        String currentGame = category;
        String map = "";
        String status = "";

        for (String rawLine : tooltipLines) {
            String line = clean(rawLine);
            if (line.isBlank()) {
                continue;
            }

            if (line.startsWith("Players:")) {
                Matcher playersMatcher = PLAYERS_PATTERN.matcher(line);
                if (playersMatcher.find()) {
                    players = Integer.parseInt(playersMatcher.group(1));
                    maxPlayers = Integer.parseInt(playersMatcher.group(2));
                }
            } else if (line.startsWith("Platform:")) {
                platform = afterColon(line);
            } else if (line.startsWith("Current Game:")) {
                currentGame = afterColon(line);
            } else if (line.startsWith("Map:")) {
                map = afterColon(line);
            } else if (looksLikeStatus(line)) {
                status = line;
            }
        }

        String shortcut = MineplexCategories.shortcutPrefix(category) + "-" + serverNumber;
        return Optional.of(new GameEntry(
                category,
                slotId,
                serverNumber,
                title,
                shortcut,
                players,
                maxPlayers,
                platform,
                currentGame,
                map,
                status
        ));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static String afterColon(String line) {
        int colon = line.indexOf(':');
        return colon >= 0 && colon + 1 < line.length() ? line.substring(colon + 1).trim() : "";
    }

    private static boolean looksLikeStatus(String line) {
        return line.equalsIgnoreCase("Recruiting")
                || line.equalsIgnoreCase("In Progress")
                || line.equalsIgnoreCase("Ending")
                || line.equalsIgnoreCase("Ended")
                || line.equalsIgnoreCase("Waiting")
                || line.equalsIgnoreCase("Starting");
    }
}

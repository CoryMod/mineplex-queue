package com.cory.mineplexqueue;

import java.util.Locale;

public record GameEntry(
        String category,
        int slotId,
        int serverNumber,
        String serverName,
        String shortcut,
        int players,
        int maxPlayers,
        String platform,
        String currentGame,
        String map,
        String status
) {
    public boolean hasPlayerCount() {
        return players >= 0 && maxPlayers > 0;
    }

    public String joinCommand() {
        return "/sv " + shortcut;
    }

    public String joinCommand(String joinPrefix) {
        return "/sv " + MineplexCategories.cleanJoinPrefix(joinPrefix) + "-" + serverNumber;
    }

    public String notificationKey() {
        return slug(category) + ":" + shortcut + ":" + slug(currentGame) + ":" + slug(map) + ":" + slug(status);
    }

    public String summary() {
        String count = hasPlayerCount() ? players + "/" + maxPlayers : "?/?";
        if (currentGame == null || currentGame.isBlank() || MineplexCategories.sameCategory(category, currentGame)) {
            return serverName + " (" + count + ", " + status + ")";
        }
        return currentGame + " on " + serverName + " (" + count + ", " + status + ")";
    }

    private static String slug(String value) {
        return value == null || value.isBlank()
                ? "unknown"
                : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
    }
}

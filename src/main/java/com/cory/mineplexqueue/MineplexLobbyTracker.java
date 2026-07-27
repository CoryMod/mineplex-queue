package com.cory.mineplexqueue;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MineplexLobbyTracker {
    private static final Pattern LOBBY_SERVER_PATTERN = Pattern.compile("\\bLobby-\\d+\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SERVER_NAME_PATTERN = Pattern.compile("\\b(?:Lobby|[A-Z]{2,5})-\\d+\\b", Pattern.CASE_INSENSITIVE);

    private static String currentServerName = "";

    private MineplexLobbyTracker() {
    }

    static void observeChat(String message) {
        if (message == null || message.isBlank()) {
            return;
        }

        Optional<String> lobbyName = findServerName(LOBBY_SERVER_PATTERN, message);
        if (lobbyName.isPresent()) {
            currentServerName = canonicalize(lobbyName.get());
            MineplexQueueClient.LOGGER.debug("Observed Mineplex lobby server {}", currentServerName);
            return;
        }

        if (!looksLikeServerStatus(message)) {
            return;
        }

        findServerName(SERVER_NAME_PATTERN, message).ifPresent(serverName -> {
            currentServerName = canonicalize(serverName);
            MineplexQueueClient.LOGGER.debug("Observed Mineplex server {}", currentServerName);
        });
    }

    static void reset() {
        currentServerName = "";
    }

    static boolean isInLobby() {
        return LOBBY_SERVER_PATTERN.matcher(currentServerName).matches();
    }

    static String currentServerLabel() {
        return currentServerName.isBlank() ? "unknown" : currentServerName;
    }

    private static Optional<String> findServerName(Pattern pattern, String message) {
        Matcher matcher = pattern.matcher(message);
        if (matcher.find()) {
            return Optional.of(matcher.group());
        }
        return Optional.empty();
    }

    private static boolean looksLikeServerStatus(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        return lower.contains("server")
                || lower.contains("lobby")
                || lower.contains("portal")
                || lower.contains("connecting")
                || lower.contains("joined")
                || lower.contains("sending")
                || lower.contains("sent");
    }

    private static String canonicalize(String serverName) {
        String cleaned = serverName.trim();
        int dash = cleaned.indexOf('-');
        if (dash < 0 || dash == cleaned.length() - 1) {
            return cleaned;
        }

        String prefix = cleaned.substring(0, dash);
        String suffix = cleaned.substring(dash + 1);
        if (prefix.equalsIgnoreCase("lobby")) {
            return "Lobby-" + suffix;
        }
        return prefix.toUpperCase(Locale.ROOT) + "-" + suffix;
    }
}

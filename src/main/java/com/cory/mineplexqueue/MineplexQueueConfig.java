package com.cory.mineplexqueue;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class MineplexQueueConfig {
    private static final int CURRENT_CONFIG_VERSION = 1;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("mineplexqueue.json");

    public int configVersion = 0;
    public boolean enabled = true;
    public boolean notificationsEnabled = true;
    public boolean debug = false;
    public boolean packetAudit = false;
    public boolean restoreHotbarSlot = true;
    public boolean hideScanMenus = true;
    public boolean pauseAutoScanWhileAfk = true;
    public boolean privateTestServer = false;
    public int scanIntervalSeconds = 45;
    public int defaultPlayerThreshold = 6;
    public int listLimit = 5;

    public List<WatchRule> watchRules = defaultWatchRules();

    static MineplexQueueConfig load() {
        if (Files.exists(PATH)) {
            try (Reader reader = Files.newBufferedReader(PATH)) {
                MineplexQueueConfig config = GSON.fromJson(reader, MineplexQueueConfig.class);
                if (config != null) {
                    boolean migrated = config.migrate();
                    config.normalize();
                    if (migrated) {
                        config.save();
                    }
                    return config;
                }
            } catch (IOException exception) {
                MineplexQueueClient.LOGGER.warn("Could not read Mineplex Queue config", exception);
            }
        }

        MineplexQueueConfig config = new MineplexQueueConfig();
        config.migrate();
        config.normalize();
        config.save();
        return config;
    }

    void save() {
        try {
            Files.createDirectories(PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(PATH)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException exception) {
            MineplexQueueClient.LOGGER.warn("Could not save Mineplex Queue config", exception);
        }
    }

    boolean matches(GameEntry entry) {
        if (!entry.hasPlayerCount() || entry.players() >= entry.maxPlayers()) {
            return false;
        }
        if (!"Recruiting".equalsIgnoreCase(entry.status())) {
            return false;
        }

        return matchingRule(entry)
                .map(rule -> entry.players() >= rule.effectiveThreshold(defaultPlayerThreshold))
                .orElse(false);
    }

    Optional<WatchRule> matchingRule(GameEntry entry) {
        return watchRules.stream()
                .filter(rule -> MineplexCategories.sameCategory(rule.category, entry.category()))
                .filter(rule -> !rule.hasGame() || rule.game.equalsIgnoreCase(entry.currentGame()))
                .findFirst();
    }

    WatchRule addWatchRule(String category, String game, Integer threshold) {
        return addWatchRule(category, game, null, threshold, null);
    }

    WatchRule addWatchRule(String category, String game, String joinPrefix, Integer threshold) {
        return addWatchRule(category, game, joinPrefix, threshold, null);
    }

    WatchRule addWatchRule(String category, String game, String joinPrefix, Integer threshold, String alertSound) {
        String canonicalCategory = canonicalName(category);
        String canonicalGame = game == null || game.isBlank() ? "" : canonicalName(game);
        Optional<WatchRule> existing = findRule(canonicalCategory, canonicalGame);
        if (existing.isPresent()) {
            WatchRule rule = existing.get();
            if (joinPrefix != null && !joinPrefix.isBlank()) {
                rule.joinPrefix = MineplexCategories.cleanJoinPrefix(joinPrefix);
            }
            if (threshold != null) {
                rule.threshold = Math.max(0, threshold);
            }
            if (alertSound != null) {
                rule.alertSound = cleanAlertSound(alertSound);
            }
            normalize();
            return rule;
        }

        WatchRule rule = new WatchRule(
                canonicalCategory,
                canonicalGame,
                MineplexCategories.cleanJoinPrefix(joinPrefix),
                threshold == null ? null : Math.max(0, threshold),
                cleanAlertSound(alertSound)
        );
        watchRules.add(rule);
        normalize();
        return findRule(canonicalCategory, canonicalGame).orElse(rule);
    }

    boolean removeWatchRule(String category, String game) {
        String canonicalCategory = canonicalName(category);
        String canonicalGame = game == null || game.isBlank() ? "" : canonicalName(game);
        return watchRules.removeIf(rule -> rule.sameTarget(canonicalCategory, canonicalGame));
    }

    Optional<WatchRule> findRule(String category, String game) {
        String canonicalCategory = canonicalName(category);
        String canonicalGame = game == null || game.isBlank() ? "" : canonicalName(game);
        return watchRules.stream()
                .filter(rule -> rule.sameTarget(canonicalCategory, canonicalGame))
                .findFirst();
    }

    boolean hasRule(String category, String game) {
        return findRule(category, game).isPresent();
    }

    int thresholdForRule(WatchRule rule) {
        return rule.effectiveThreshold(defaultPlayerThreshold);
    }

    List<String> watchedCategories() {
        List<String> categories = new ArrayList<>();
        for (WatchRule rule : watchRules) {
            boolean exists = categories.stream().anyMatch(category -> MineplexCategories.sameCategory(category, rule.category));
            if (!exists) {
                categories.add(rule.category);
            }
        }
        return categories;
    }

    String watchedSummary() {
        if (watchRules.isEmpty()) {
            return "nothing";
        }

        List<String> entries = new ArrayList<>();
        for (WatchRule rule : watchRules) {
            entries.add(rule.summary(defaultPlayerThreshold));
        }
        return String.join(", ", entries);
    }

    String canonicalName(String value) {
        return toTitleish(stripSurroundingQuotes(value));
    }

    private boolean migrate() {
        if (configVersion > CURRENT_CONFIG_VERSION) {
            MineplexQueueClient.LOGGER.warn(
                    "Mineplex Queue config version {} is newer than supported version {}",
                    configVersion,
                    CURRENT_CONFIG_VERSION
            );
            return false;
        }

        if (configVersion < CURRENT_CONFIG_VERSION) {
            // Future config migrations should be added here before bumping the stored version.
            configVersion = CURRENT_CONFIG_VERSION;
            return true;
        }

        return false;
    }

    private void normalize() {
        if (watchRules == null) {
            watchRules = new ArrayList<>();
        }

        List<WatchRule> deduped = new ArrayList<>();
        for (WatchRule rule : watchRules) {
            if (rule == null || rule.category == null || rule.category.isBlank()) {
                continue;
            }

            String category = canonicalName(rule.category);
            String game = rule.game == null || rule.game.isBlank() ? "" : canonicalName(rule.game);
            String joinPrefix = MineplexCategories.cleanJoinPrefix(rule.joinPrefix);
            Integer threshold = rule.threshold == null ? null : Math.max(0, rule.threshold);
            String alertSound = cleanAlertSound(rule.alertSound);

            Optional<WatchRule> existing = deduped.stream()
                    .filter(candidate -> candidate.sameTarget(category, game))
                    .findFirst();
            if (existing.isPresent()) {
                if (!joinPrefix.isBlank()) {
                    existing.get().joinPrefix = joinPrefix;
                }
                if (threshold != null) {
                    existing.get().threshold = threshold;
                }
                if (!alertSound.isBlank()) {
                    existing.get().alertSound = alertSound;
                }
            } else {
                deduped.add(new WatchRule(category, game, joinPrefix, threshold, alertSound));
            }
        }
        watchRules = deduped;

        scanIntervalSeconds = Math.max(10, scanIntervalSeconds);
        defaultPlayerThreshold = Math.max(0, defaultPlayerThreshold);
        listLimit = Math.max(1, Math.min(25, listLimit));
    }

    private static List<WatchRule> defaultWatchRules() {
        return new ArrayList<>(List.of(
                new WatchRule("Mixed Arcade", "Snake", "MIN", null),
                new WatchRule("Mixed Arcade", "Sheep Quest", "MIN", null)
        ));
    }

    private static String toTitleish(String value) {
        String trimmed = stripSurroundingQuotes(value);
        if (trimmed.isEmpty()) {
            return trimmed;
        }

        String[] parts = trimmed.toLowerCase(Locale.ROOT).split("\\s+");
        List<String> titled = new ArrayList<>();
        for (String part : parts) {
            titled.add(part.substring(0, 1).toUpperCase(Locale.ROOT) + part.substring(1));
        }
        return String.join(" ", titled);
    }

    static String stripSurroundingQuotes(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.length() >= 2) {
            char first = trimmed.charAt(0);
            char last = trimmed.charAt(trimmed.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return trimmed.substring(1, trimmed.length() - 1).trim();
            }
        }
        return trimmed;
    }

    static String cleanAlertSound(String value) {
        String cleaned = stripSurroundingQuotes(value).trim().toLowerCase(Locale.ROOT);
        if (cleaned.isBlank()
                || cleaned.equals("none")
                || cleaned.equals("off")
                || cleaned.equals("silent")) {
            return "";
        }

        if (!cleaned.contains(":")) {
            cleaned = "minecraft:" + cleaned;
        }

        Identifier identifier = Identifier.tryParse(cleaned);
        return identifier == null ? "" : identifier.toString();
    }
}

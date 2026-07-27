package com.cory.mineplexqueue;

public final class WatchRule {
    public String category = "Mixed Arcade";
    public String game = "";
    public String joinPrefix = "";
    public String alertSound = "";
    public Integer threshold = null;

    public WatchRule() {
    }

    WatchRule(String category, String game, String joinPrefix, Integer threshold) {
        this(category, game, joinPrefix, threshold, "");
    }

    WatchRule(String category, String game, String joinPrefix, Integer threshold, String alertSound) {
        this.category = category;
        this.game = game == null ? "" : game;
        this.joinPrefix = joinPrefix == null ? "" : joinPrefix;
        this.threshold = threshold;
        this.alertSound = alertSound == null ? "" : alertSound;
    }

    boolean hasGame() {
        return game != null && !game.isBlank();
    }

    boolean sameTarget(String otherCategory, String otherGame) {
        boolean categoryMatches = category.equalsIgnoreCase(otherCategory);
        String gameValue = game == null ? "" : game;
        String otherGameValue = otherGame == null ? "" : otherGame;
        return categoryMatches && gameValue.equalsIgnoreCase(otherGameValue);
    }

    int effectiveThreshold(int defaultThreshold) {
        return threshold == null ? defaultThreshold : Math.max(0, threshold);
    }

    String effectiveJoinPrefix() {
        return joinPrefix == null || joinPrefix.isBlank()
                ? MineplexCategories.shortcutPrefix(category)
                : MineplexCategories.cleanJoinPrefix(joinPrefix);
    }

    boolean hasAlertSound() {
        return alertSound != null && !alertSound.isBlank();
    }

    String effectiveAlertSound() {
        return MineplexQueueConfig.cleanAlertSound(alertSound);
    }

    String summary(int defaultThreshold) {
        String target = hasGame() ? category + " > " + game : category;
        String sound = hasAlertSound() ? " sound " + effectiveAlertSound() : "";
        return target + " [" + effectiveJoinPrefix() + "] >= " + effectiveThreshold(defaultThreshold) + sound;
    }
}

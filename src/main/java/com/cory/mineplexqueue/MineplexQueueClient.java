package com.cory.mineplexqueue;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MineplexQueueClient implements ClientModInitializer {
    public static final String MOD_ID = "mineplexqueue";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static final Pattern WATCH_WITH_THRESHOLD = Pattern.compile("(?i)^(.+?)\\s+threshold\\s+(\\d+)\\s*$");
    private static final Pattern WATCH_OPTION_PATTERN = Pattern.compile("(?i)(?:^|\\s)(category|game|join|threshold|sound|alert)(?=\\s|$)");
    private static final List<String> COMMON_MIXED_ARCADE_GAMES = List.of(
            "Snake",
            "Sheep Quest",
            "Runner",
            "Micro Battles",
            "Dragons",
            "Bomb Lobbers",
            "One in the Quiver",
            "Spleef",
            "Gladiators",
            "Death Tag",
            "Evolution"
    );
    private static final List<String> THRESHOLD_SUGGESTIONS = List.of("0", "4", "6", "7", "8", "10", "12");
    private static final List<String> LIST_LIMIT_SUGGESTIONS = List.of("1", "3", "5", "10", "15", "25");
    private static final List<String> INTERVAL_SUGGESTIONS = List.of("15", "30", "45", "60", "120");
    private static final List<String> ALERT_SOUND_SUGGESTIONS = List.of(
            "none",
            "minecraft:entity.experience_orb.pickup",
            "minecraft:entity.player.levelup",
            "minecraft:block.note_block.pling",
            "minecraft:block.note_block.bell",
            "minecraft:block.note_block.chime",
            "minecraft:block.note_block.bit",
            "minecraft:block.note_block.xylophone",
            "minecraft:block.amethyst_block.chime",
            "minecraft:block.bell.use",
            "minecraft:ui.button.click"
    );

    private MineplexQueueConfig config;
    private MineplexScanner scanner;

    @Override
    public void onInitializeClient() {
        config = MineplexQueueConfig.load();
        activeConfig = config;
        scanner = new MineplexScanner(config);

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> MineplexLobbyTracker.reset());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> MineplexLobbyTracker.reset());
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> MineplexLobbyTracker.observeChat(message.getString()));
        ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) ->
                MineplexLobbyTracker.observeChat(message.getString()));
        ClientTickEvents.END_CLIENT_TICK.register(scanner::tick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommandManager.literal("mpq")
                        .executes(context -> showStatus(context.getSource()))
                        .then(ClientCommandManager.literal("scan")
                                .executes(context -> {
                                    scanner.requestManualScan();
                                    send(Text.literal("[MPQ] Scan queued.").formatted(Formatting.AQUA));
                                    return 1;
                                }))
                        .then(ClientCommandManager.literal("config")
                                .executes(context -> showConfigStatus(context.getSource()))
                                .then(ClientCommandManager.literal("enabled")
                                        .executes(context -> setEnabled(!config.enabled))
                                        .then(ClientCommandManager.literal("on").executes(context -> setEnabled(true)))
                                        .then(ClientCommandManager.literal("off").executes(context -> setEnabled(false))))
                                .then(ClientCommandManager.literal("afkpause")
                                        .executes(context -> setAfkPause(!config.pauseAutoScanWhileAfk))
                                        .then(ClientCommandManager.literal("on").executes(context -> setAfkPause(true)))
                                        .then(ClientCommandManager.literal("off").executes(context -> setAfkPause(false))))
                                .then(ClientCommandManager.literal("notifications")
                                        .executes(context -> setNotifications(!config.notificationsEnabled))
                                        .then(ClientCommandManager.literal("on").executes(context -> setNotifications(true)))
                                        .then(ClientCommandManager.literal("off").executes(context -> setNotifications(false))))
                                .then(ClientCommandManager.literal("threshold")
                                        .executes(context -> {
                                            send(Text.literal("[MPQ] Default threshold is " + config.defaultPlayerThreshold + ".")
                                                    .formatted(Formatting.AQUA));
                                            return 1;
                                        })
                                        .then(ClientCommandManager.argument("players", IntegerArgumentType.integer(0, 100))
                                                .suggests(MineplexQueueClient::suggestThresholdValues)
                                                .executes(context -> {
                                                    config.defaultPlayerThreshold = IntegerArgumentType.getInteger(context, "players");
                                                    config.save();
                                                    send(Text.literal("[MPQ] Default threshold set to " + config.defaultPlayerThreshold + ".")
                                                            .formatted(Formatting.GREEN));
                                                    return 1;
                                                })))
                                .then(ClientCommandManager.literal("listlimit")
                                        .executes(context -> {
                                            send(Text.literal("[MPQ] Match list limit is " + config.listLimit + ".")
                                                    .formatted(Formatting.AQUA));
                                            return 1;
                                        })
                                        .then(ClientCommandManager.argument("matches", IntegerArgumentType.integer(1, 25))
                                                .suggests(MineplexQueueClient::suggestListLimitValues)
                                                .executes(context -> {
                                                    config.listLimit = IntegerArgumentType.getInteger(context, "matches");
                                                    config.save();
                                                    send(Text.literal("[MPQ] Match list limit set to " + config.listLimit + ".")
                                                            .formatted(Formatting.GREEN));
                                                    return 1;
                                                })))
                                .then(ClientCommandManager.literal("interval")
                                        .executes(context -> {
                                            send(Text.literal("[MPQ] Automatic checking interval is " + config.scanIntervalSeconds + " seconds.")
                                                    .formatted(Formatting.AQUA));
                                            return 1;
                                        })
                                        .then(ClientCommandManager.argument("seconds", IntegerArgumentType.integer(10, 600))
                                                .suggests(MineplexQueueClient::suggestIntervalValues)
                                                .executes(context -> {
                                                    config.scanIntervalSeconds = IntegerArgumentType.getInteger(context, "seconds");
                                                    scanner.resetAutoScanTimer();
                                                    config.save();
                                                    send(Text.literal("[MPQ] Automatic checking interval set to " + config.scanIntervalSeconds + " seconds.")
                                                            .formatted(Formatting.GREEN));
                                                    return 1;
                                                })))
                                .then(ClientCommandManager.literal("debug")
                                        .executes(context -> setDebug(!config.debug))
                                        .then(ClientCommandManager.literal("on").executes(context -> setDebug(true)))
                                        .then(ClientCommandManager.literal("off").executes(context -> setDebug(false))))
                                .then(ClientCommandManager.literal("stealth")
                                        .executes(context -> setStealth(!config.hideScanMenus))
                                        .then(ClientCommandManager.literal("on").executes(context -> setStealth(true)))
                                        .then(ClientCommandManager.literal("off").executes(context -> setStealth(false)))))
                        .then(ClientCommandManager.literal("admin")
                                .executes(context -> showAdminStatus(context.getSource()))
                                .then(ClientCommandManager.literal("packetaudit")
                                        .executes(context -> showPacketAuditWarning())
                                        .then(ClientCommandManager.literal("confirm")
                                                .executes(context -> setPacketAudit(true)))
                                        .then(ClientCommandManager.literal("on")
                                                .executes(context -> requireAdminConfirm("/mpq admin packetaudit on confirm"))
                                                .then(ClientCommandManager.literal("confirm")
                                                        .executes(context -> setPacketAudit(true))))
                                        .then(ClientCommandManager.literal("off")
                                                .executes(context -> setPacketAudit(false))))
                                .then(ClientCommandManager.literal("testserver")
                                        .executes(context -> showPrivateTestServerWarning())
                                        .then(ClientCommandManager.literal("confirm")
                                                .executes(context -> setPrivateTestServer(true)))
                                        .then(ClientCommandManager.literal("on")
                                                .executes(context -> requireAdminConfirm("/mpq admin testserver on confirm"))
                                                .then(ClientCommandManager.literal("confirm")
                                                        .executes(context -> setPrivateTestServer(true))))
                                        .then(ClientCommandManager.literal("off")
                                                .executes(context -> setPrivateTestServer(false)))))
                        .then(ClientCommandManager.literal("watch")
                                .then(ClientCommandManager.literal("list")
                                        .executes(context -> {
                                            send(Text.literal("[MPQ] Watching: " + config.watchedSummary())
                                                    .formatted(Formatting.AQUA));
                                            return 1;
                                        }))
                                .then(ClientCommandManager.literal("add")
                                        .then(ClientCommandManager.argument("target", StringArgumentType.greedyString())
                                                .suggests(this::suggestWatchAddOptions)
                                                .executes(context -> {
                                                    WatchAddRequest request = parseWatchAddRequest(StringArgumentType.getString(context, "target"));
                                                    return addWatchRule(request);
                                                })))
                                .then(ClientCommandManager.literal("remove")
                                        .then(ClientCommandManager.argument("target", StringArgumentType.greedyString())
                                                .suggests(this::suggestWatchRemoveOptions)
                                                .executes(context -> {
                                                    WatchTarget target = parseWatchTarget(StringArgumentType.getString(context, "target"));
                                                    String category = config.canonicalName(target.category());
                                                    String game = target.game().isBlank() ? "" : config.canonicalName(target.game());
                                                    String label = game.isBlank() ? category : category + " > " + game;
                                                    if (config.removeWatchRule(category, game)) {
                                                        config.save();
                                                        send(Text.literal("[MPQ] Removed " + label + ".").formatted(Formatting.YELLOW));
                                                        return 1;
                                                    }
                                                    send(Text.literal("[MPQ] Was not watching " + label + ".").formatted(Formatting.RED));
                                                    return 0;
                                                }))))
        ));

        LOGGER.info("Mineplex Queue initialized");
    }

    private int addWatchRule(WatchAddRequest request) {
        String category = config.canonicalName(request.category());
        String game = request.game().isBlank() ? "" : config.canonicalName(request.game());
        boolean wasWatching = config.hasRule(category, game);
        int oldThreshold = config.findRule(category, game)
                .map(config::thresholdForRule)
                .orElse(config.defaultPlayerThreshold);
        String oldJoinPrefix = config.findRule(category, game)
                .map(WatchRule::effectiveJoinPrefix)
                .orElse("");
        String oldAlertSound = config.findRule(category, game)
                .map(WatchRule::effectiveAlertSound)
                .orElse("");

        WatchRule rule = config.addWatchRule(category, game, request.joinPrefix(), request.threshold(), request.alertSound());
        int newThreshold = config.thresholdForRule(rule);
        String newJoinPrefix = rule.effectiveJoinPrefix();
        String newAlertSound = rule.effectiveAlertSound();
        config.save();

        if (!wasWatching) {
            send(Text.literal("[MPQ] Added " + rule.summary(config.defaultPlayerThreshold) + ".")
                    .formatted(Formatting.GREEN));
            return 1;
        }
        boolean thresholdChanged = request.threshold() != null && oldThreshold != newThreshold;
        boolean joinChanged = request.joinPrefix() != null
                && !MineplexCategories.cleanJoinPrefix(oldJoinPrefix).equals(newJoinPrefix);
        boolean soundChanged = request.alertSound() != null
                && !MineplexQueueConfig.cleanAlertSound(oldAlertSound).equals(newAlertSound);
        if (wasWatching && (thresholdChanged || joinChanged || soundChanged)) {
            send(Text.literal("[MPQ] Updated " + rule.summary(config.defaultPlayerThreshold) + ".")
                    .formatted(Formatting.GREEN));
            return 1;
        }

        send(Text.literal("[MPQ] Already watching " + rule.summary(config.defaultPlayerThreshold) + ".")
                .formatted(Formatting.YELLOW));
        return 0;
    }

    private int showStatus(FabricClientCommandSource source) {
        source.sendFeedback(Text.literal("[MPQ] Automatic checking " + (config.enabled ? "on" : "off")
                + ", afkpause " + (config.pauseAutoScanWhileAfk ? "on" : "off")
                + ", notifications " + (config.notificationsEnabled ? "on" : "off")
                + ", default threshold " + config.defaultPlayerThreshold
                + ", list limit " + config.listLimit
                + ", Mineplex server " + MineplexLobbyTracker.currentServerLabel()
                + ", watching " + config.watchedSummary() + ".").formatted(Formatting.AQUA));
        return 1;
    }

    private int showConfigStatus(FabricClientCommandSource source) {
        source.sendFeedback(Text.literal("[MPQ] Config: automatic checking " + (config.enabled ? "on" : "off")
                + ", afkpause " + (config.pauseAutoScanWhileAfk ? "on" : "off")
                + ", notifications " + (config.notificationsEnabled ? "on" : "off")
                + ", threshold " + config.defaultPlayerThreshold
                + ", listlimit " + config.listLimit
                + ", interval " + config.scanIntervalSeconds + "s"
                + ", debug " + (config.debug ? "on" : "off")
                + ", stealth " + (config.hideScanMenus ? "on" : "off") + ".").formatted(Formatting.AQUA));
        return 1;
    }

    private int showAdminStatus(FabricClientCommandSource source) {
        source.sendFeedback(Text.literal("[MPQ] Admin: packet audit " + (config.packetAudit ? "on" : "off")
                + ", private test server " + (config.privateTestServer ? "on" : "off")
                + ". Enable with /mpq admin <tool> on confirm.")
                .formatted(Formatting.YELLOW));
        return 1;
    }

    private int showPacketAuditWarning() {
        send(Text.literal("[MPQ] Packet audit is for local private-server debugging. Enable with /mpq admin packetaudit on confirm.")
                .formatted(Formatting.YELLOW));
        return 1;
    }

    private int showPrivateTestServerWarning() {
        send(Text.literal("[MPQ] Private test server mode allows scanning on non-Mineplex servers only. Enable with /mpq admin testserver on confirm.")
                .formatted(Formatting.YELLOW));
        return 1;
    }

    private int requireAdminConfirm(String command) {
        send(Text.literal("[MPQ] Confirmation required: " + command)
                .formatted(Formatting.YELLOW));
        return 0;
    }

    private int setEnabled(boolean enabled) {
        config.enabled = enabled;
        if (enabled) {
            scanner.resetAutoScanTimer();
        }
        config.save();
        send(Text.literal("[MPQ] Automatic checking " + (enabled ? "enabled." : "disabled."))
                .formatted(enabled ? Formatting.GREEN : Formatting.RED));
        return 1;
    }

    private int setAfkPause(boolean enabled) {
        config.pauseAutoScanWhileAfk = enabled;
        if (enabled) {
            scanner.resetAutoScanTimer();
        }
        config.save();
        send(Text.literal("[MPQ] AFK automatic-checking pause " + (enabled ? "enabled." : "disabled."))
                .formatted(enabled ? Formatting.GREEN : Formatting.YELLOW));
        return 1;
    }

    private int setNotifications(boolean enabled) {
        config.notificationsEnabled = enabled;
        config.save();
        send(Text.literal("[MPQ] Notifications " + (enabled ? "enabled." : "disabled."))
                .formatted(enabled ? Formatting.GREEN : Formatting.YELLOW));
        return 1;
    }

    private int setDebug(boolean enabled) {
        config.debug = enabled;
        config.save();
        send(Text.literal("[MPQ] Debug " + (enabled ? "enabled." : "disabled."))
                .formatted(enabled ? Formatting.GREEN : Formatting.YELLOW));
        return 1;
    }

    private int setPacketAudit(boolean enabled) {
        config.packetAudit = enabled;
        config.save();
        send(Text.literal("[MPQ] Packet audit " + (enabled ? "enabled. Outgoing scan packets will be logged locally." : "disabled."))
                .formatted(enabled ? Formatting.GREEN : Formatting.YELLOW));
        return 1;
    }

    private int setPrivateTestServer(boolean enabled) {
        config.privateTestServer = enabled;
        if (enabled) {
            scanner.resetAutoScanTimer();
        }
        config.save();
        send(Text.literal("[MPQ] Private test server mode " + (enabled ? "enabled for non-Mineplex servers." : "disabled."))
                .formatted(enabled ? Formatting.GREEN : Formatting.YELLOW));
        return 1;
    }

    private int setStealth(boolean enabled) {
        config.hideScanMenus = enabled;
        config.save();
        send(Text.literal("[MPQ] Stealth scanning " + (enabled ? "enabled." : "disabled."))
                .formatted(enabled ? Formatting.GREEN : Formatting.YELLOW));
        return 1;
    }

    private static WatchAddRequest parseWatchAddRequest(String raw) {
        String trimmed = raw.trim();

        Map<String, String> options = parseWatchOptions(trimmed);
        if (options.containsKey("category")
                || options.containsKey("game")
                || options.containsKey("join")
                || options.containsKey("sound")
                || options.containsKey("alert")) {
            String category = options.getOrDefault("category", "Mixed Arcade");
            String game = options.getOrDefault("game", "");
            String joinPrefix = options.get("join");
            Integer threshold = parseThreshold(options.get("threshold"));
            String alertSound = options.containsKey("sound") ? options.get("sound") : options.get("alert");
            return new WatchAddRequest(
                    clean(category),
                    clean(game),
                    joinPrefix == null ? null : clean(joinPrefix),
                    threshold,
                    alertSound == null ? null : clean(alertSound)
            );
        }

        Matcher thresholdMatcher = WATCH_WITH_THRESHOLD.matcher(trimmed);
        Integer threshold = null;
        if (thresholdMatcher.matches()) {
            trimmed = thresholdMatcher.group(1);
            threshold = Integer.parseInt(thresholdMatcher.group(2));
        }

        String game = startsWithKeyword(trimmed, "game")
                ? trimmed.substring("game".length()).trim()
                : trimmed;
        return new WatchAddRequest("Mixed Arcade", clean(game), null, threshold, null);
    }

    private static WatchTarget parseWatchTarget(String raw) {
        String trimmed = raw.trim();
        if (startsWithKeyword(trimmed, "category")) {
            String rest = trimmed.substring("category".length()).trim();
            int gameIndex = lastKeywordIndex(rest, "game");
            if (gameIndex >= 0) {
                return new WatchTarget(clean(rest.substring(0, gameIndex)), clean(rest.substring(gameIndex + " game ".length())));
            }
            return new WatchTarget(clean(rest), "");
        }
        if (startsWithKeyword(trimmed, "game")) {
            return new WatchTarget("Mixed Arcade", clean(trimmed.substring("game".length()).trim()));
        }

        return new WatchTarget("Mixed Arcade", clean(trimmed));
    }

    private static Map<String, String> parseWatchOptions(String raw) {
        Matcher matcher = WATCH_OPTION_PATTERN.matcher(raw);
        Map<String, int[]> ranges = new LinkedHashMap<>();
        while (matcher.find()) {
            ranges.put(matcher.group(1).toLowerCase(Locale.ROOT), new int[]{matcher.start(1), matcher.end(1)});
        }

        List<Map.Entry<String, int[]>> ordered = new java.util.ArrayList<>(ranges.entrySet());
        Map<String, String> values = new LinkedHashMap<>();
        for (int index = 0; index < ordered.size(); index++) {
            Map.Entry<String, int[]> current = ordered.get(index);
            int valueStart = current.getValue()[1];
            int valueEnd = index + 1 < ordered.size() ? ordered.get(index + 1).getValue()[0] : raw.length();
            values.put(current.getKey(), raw.substring(valueStart, valueEnd).trim());
        }
        return values;
    }

    private static Integer parseThreshold(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static int lastKeywordIndex(String value, String keyword) {
        return value.toLowerCase().lastIndexOf(" " + keyword.toLowerCase() + " ");
    }

    private static boolean startsWithKeyword(String value, String keyword) {
        return value.equalsIgnoreCase(keyword) || value.regionMatches(true, 0, keyword + " ", 0, keyword.length() + 1);
    }

    private static String clean(String value) {
        return MineplexQueueConfig.stripSurroundingQuotes(value);
    }

    private CompletableFuture<Suggestions> suggestWatchAddOptions(CommandContext<FabricClientCommandSource> context, SuggestionsBuilder builder) {
        String input = builder.getInput();
        int cursor = input.length();
        String raw = input.substring(builder.getStart(), cursor);
        OptionCursor optionCursor = currentOption(raw);
        if (optionCursor != null) {
            SuggestionsBuilder valueBuilder = builder.createOffset(builder.getStart() + optionCursor.valueStart());
            Map<String, String> options = parseWatchOptions(raw);
            String category = clean(options.getOrDefault("category", "Mixed Arcade"));
            List<String> values = switch (optionCursor.option()) {
                case "category" -> categorySuggestions();
                case "game" -> gameSuggestions(category);
                case "join" -> joinPrefixSuggestions(category);
                case "threshold" -> THRESHOLD_SUGGESTIONS;
                case "sound", "alert" -> ALERT_SOUND_SUGGESTIONS;
                default -> List.of();
            };

            if (!isCompleteOptionValue(optionCursor, values)) {
                suggestValues(valueBuilder, optionCursor.value(), values, shouldAppendSpaceAfterOptionValue(optionCursor.option()));
                return valueBuilder.buildFuture();
            }
        }

        int tokenStart = tokenStart(input, builder.getStart(), cursor);
        SuggestionsBuilder tokenBuilder = builder.createOffset(tokenStart);
        String optionsText = raw.toLowerCase(Locale.ROOT);
        String token = input.substring(tokenStart, cursor).toLowerCase(Locale.ROOT);

        suggestOption(tokenBuilder, optionsText, token, "category");
        suggestOption(tokenBuilder, optionsText, token, "join");
        suggestOption(tokenBuilder, optionsText, token, "threshold");
        suggestOption(tokenBuilder, optionsText, token, "sound");
        suggestOption(tokenBuilder, optionsText, token, "game");
        if (parseWatchOptions(raw).isEmpty() && !token.isBlank()) {
            suggestValues(tokenBuilder, token, gameSuggestions("Mixed Arcade"), true);
        }
        return tokenBuilder.buildFuture();
    }

    private CompletableFuture<Suggestions> suggestWatchRemoveOptions(CommandContext<FabricClientCommandSource> context, SuggestionsBuilder builder) {
        String raw = builder.getInput().substring(builder.getStart());
        SuggestionsBuilder targetBuilder = builder.createOffset(builder.getStart());
        suggestLiteral(targetBuilder, raw, "category ");
        suggestLiteral(targetBuilder, raw, "game ");
        suggestValues(targetBuilder, raw, removeTargetSuggestions(), false);
        return targetBuilder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestThresholdValues(CommandContext<FabricClientCommandSource> context, SuggestionsBuilder builder) {
        suggestValues(builder, remaining(builder), THRESHOLD_SUGGESTIONS, false);
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestListLimitValues(CommandContext<FabricClientCommandSource> context, SuggestionsBuilder builder) {
        suggestValues(builder, remaining(builder), LIST_LIMIT_SUGGESTIONS, false);
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestIntervalValues(CommandContext<FabricClientCommandSource> context, SuggestionsBuilder builder) {
        suggestValues(builder, remaining(builder), INTERVAL_SUGGESTIONS, false);
        return builder.buildFuture();
    }

    private List<String> categorySuggestions() {
        Set<String> suggestions = new LinkedHashSet<>(MineplexCategories.knownCategories());
        for (WatchRule rule : config.watchRules) {
            if (rule.category != null && !rule.category.isBlank()) {
                suggestions.add(rule.category);
            }
        }
        return new ArrayList<>(suggestions);
    }

    private List<String> gameSuggestions(String category) {
        Set<String> suggestions = new LinkedHashSet<>();
        if (MineplexCategories.sameCategory(category, "Mixed Arcade")) {
            suggestions.addAll(COMMON_MIXED_ARCADE_GAMES);
        }
        for (WatchRule rule : config.watchRules) {
            if (rule.hasGame() && MineplexCategories.sameCategory(rule.category, category)) {
                suggestions.add(rule.game);
            }
        }
        return new ArrayList<>(suggestions);
    }

    private List<String> joinPrefixSuggestions(String category) {
        Set<String> suggestions = new LinkedHashSet<>();
        if (category != null && !category.isBlank()) {
            suggestions.add(MineplexCategories.shortcutPrefix(category));
        }
        suggestions.addAll(MineplexCategories.knownJoinPrefixes());
        for (WatchRule rule : config.watchRules) {
            String prefix = rule.effectiveJoinPrefix();
            if (!prefix.isBlank()) {
                suggestions.add(prefix);
            }
        }
        return new ArrayList<>(suggestions);
    }

    private List<String> removeTargetSuggestions() {
        List<String> suggestions = new ArrayList<>();
        for (WatchRule rule : config.watchRules) {
            if (rule.hasGame()) {
                if (MineplexCategories.sameCategory(rule.category, "Mixed Arcade")) {
                    suggestions.add(rule.game);
                    suggestions.add("game " + rule.game);
                }
                suggestions.add("category " + rule.category + " game " + rule.game);
            } else {
                suggestions.add("category " + rule.category);
            }
        }
        return suggestions;
    }

    private static void suggestOption(SuggestionsBuilder builder, String optionsText, String token, String option) {
        if (!hasWatchOption(optionsText, option) && option.startsWith(token)) {
            builder.suggest(option + " ");
        }
    }

    private static boolean shouldAppendSpaceAfterOptionValue(String option) {
        return !option.equals("threshold") && !option.equals("sound") && !option.equals("alert");
    }

    private static void suggestValues(SuggestionsBuilder builder, String typedValue, Iterable<String> values, boolean appendSpace) {
        Set<String> seen = new LinkedHashSet<>();
        for (String value : values) {
            if (value == null || value.isBlank()) {
                continue;
            }

            String suggestion = value.trim();
            if (seen.add(suggestion.toLowerCase(Locale.ROOT)) && matchesSuggestion(suggestion, typedValue)) {
                builder.suggest(appendSpace ? suggestion + " " : suggestion);
            }
        }
    }

    private static void suggestLiteral(SuggestionsBuilder builder, String typedValue, String suggestion) {
        if (matchesSuggestion(suggestion.trim(), typedValue)) {
            builder.suggest(suggestion);
        }
    }

    private static boolean matchesSuggestion(String suggestion, String typedValue) {
        String typed = MineplexQueueConfig.stripSurroundingQuotes(typedValue).trim();
        if (typed.isBlank()) {
            return true;
        }

        String lowerSuggestion = suggestion.toLowerCase(Locale.ROOT);
        String lowerTyped = typed.toLowerCase(Locale.ROOT);
        return lowerSuggestion.startsWith(lowerTyped)
                || MineplexCategories.normalize(suggestion).startsWith(MineplexCategories.normalize(typed));
    }

    private static boolean hasWatchOption(String optionsText, String option) {
        return Pattern.compile("(?i)(?:^|\\s)" + Pattern.quote(option) + "(?=\\s|$)")
                .matcher(optionsText)
                .find();
    }

    private static OptionCursor currentOption(String raw) {
        Matcher matcher = WATCH_OPTION_PATTERN.matcher(raw);
        String option = null;
        int optionEnd = -1;
        while (matcher.find()) {
            option = matcher.group(1).toLowerCase(Locale.ROOT);
            optionEnd = matcher.end(1);
        }
        if (option == null) {
            return null;
        }

        int valueStart = optionEnd;
        while (valueStart < raw.length() && Character.isWhitespace(raw.charAt(valueStart))) {
            valueStart++;
        }

        String value = raw.substring(valueStart);
        boolean cursorAfterWhitespace = !raw.isEmpty() && Character.isWhitespace(raw.charAt(raw.length() - 1));
        return new OptionCursor(option, valueStart, value, cursorAfterWhitespace);
    }

    private static boolean isCompleteOptionValue(OptionCursor optionCursor, Iterable<String> values) {
        if (!optionCursor.cursorAfterWhitespace() || optionCursor.value().isBlank()) {
            return false;
        }

        String typed = MineplexQueueConfig.stripSurroundingQuotes(optionCursor.value()).trim();
        for (String value : values) {
            if (value != null && value.equalsIgnoreCase(typed)) {
                return true;
            }
        }
        return false;
    }

    private static int tokenStart(String input, int argumentStart, int cursor) {
        int tokenStart = cursor;
        while (tokenStart > argumentStart && !Character.isWhitespace(input.charAt(tokenStart - 1))) {
            tokenStart--;
        }
        return tokenStart;
    }

    private static String remaining(SuggestionsBuilder builder) {
        return builder.getInput().substring(builder.getStart());
    }

    private record OptionCursor(String option, int valueStart, String value, boolean cursorAfterWhitespace) {
    }

    private record WatchAddRequest(String category, String game, String joinPrefix, Integer threshold, String alertSound) {
    }

    private record WatchTarget(String category, String game) {
    }

    static void send(Text text) {
        var client = net.minecraft.client.MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.sendMessage(text, false);
        }
    }

    static boolean isPacketAuditEnabled() {
        return activeConfig != null && activeConfig.packetAudit;
    }

    private static MineplexQueueConfig activeConfig;
}

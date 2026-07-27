package com.cory.mineplexqueue;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

final class MineplexScanner {
    private static final int TICKS_PER_SECOND = 20;
    private static final int STATE_TIMEOUT_TICKS = 8 * TICKS_PER_SECOND;
    private static final int AFK_THRESHOLD_TICKS = 120 * TICKS_PER_SECOND;
    private static final double POSITION_EPSILON = 0.0001D;
    private static final float ROTATION_EPSILON = 0.1F;

    private final MineplexQueueConfig config;
    private final List<String> categoriesToScan = new ArrayList<>();
    private final List<String> missingCategories = new ArrayList<>();
    private final List<GameEntry> pendingEntries = new ArrayList<>();

    private State state = State.IDLE;
    private int ticksUntilAutoScan;
    private int ticksInState;
    private int previousSelectedSlot = -1;
    private int plannedCategoryCount;
    private int scannedCategoryCount;
    private int inactiveTicks;
    private double lastX;
    private double lastY;
    private double lastZ;
    private float lastYaw;
    private float lastPitch;
    private String currentCategory = "";
    private boolean manualScanRequested;
    private boolean manualScanActive;
    private boolean hasActivitySample;
    private boolean automaticCheckPausedForAfk;

    MineplexScanner(MineplexQueueConfig config) {
        this.config = config;
        resetAutoScanTimer();
    }

    void tick(MinecraftClient client) {
        try {
            if (!canRun(client)) {
                if (manualScanRequested && hasClientContext(client)) {
                    MineplexQueueClient.send(Text.literal(scanBlockReason(client)).formatted(Formatting.YELLOW));
                }
                resetIfActive(client);
                return;
            }

            updateActivity(client);
            if (state == State.IDLE) {
                tickIdle(client);
                return;
            }

            ticksInState++;
            if (ticksInState > STATE_TIMEOUT_TICKS) {
                abort(client, "Timed out while scanning " + activeScanLabel() + ".");
                return;
            }

            switch (state) {
                case OPENING_NEXT_BROWSER -> openNextBrowser(client);
                case WAITING_FOR_BROWSER -> waitForBrowser(client);
                case WAITING_FOR_CATEGORY -> waitForCategory(client);
                case IDLE -> {
                }
            }
        } finally {
            PacketAudit.tick();
        }
    }

    void requestManualScan() {
        manualScanRequested = true;
    }

    void resetAutoScanTimer() {
        ticksUntilAutoScan = Math.max(10, config.scanIntervalSeconds) * TICKS_PER_SECOND;
    }

    private boolean canRun(MinecraftClient client) {
        return hasClientContext(client) && canScanCurrentServer(client);
    }

    private boolean hasClientContext(MinecraftClient client) {
        return client.player != null
                && client.world != null
                && client.interactionManager != null;
    }

    private void tickIdle(MinecraftClient client) {
        boolean afkPaused = config.enabled && config.pauseAutoScanWhileAfk && isAfk();
        boolean shouldAutoScan = false;
        if (config.enabled && !afkPaused) {
            ticksUntilAutoScan--;
            shouldAutoScan = ticksUntilAutoScan <= 0;
        } else if (afkPaused) {
            if (!automaticCheckPausedForAfk) {
                debug("Automatic checking paused while AFK.");
            }
            automaticCheckPausedForAfk = true;
            resetAutoScanTimer();
        }

        if (!manualScanRequested && !shouldAutoScan) {
            return;
        }

        if (client.currentScreen != null) {
            if (manualScanRequested) {
                MineplexQueueClient.send(Text.literal("[MPQ] Close the current screen, then scan again.")
                        .formatted(Formatting.YELLOW));
                manualScanRequested = false;
            }
            resetAutoScanTimer();
            return;
        }

        boolean manual = manualScanRequested;
        manualScanRequested = false;
        resetAutoScanTimer();
        startScan(client, manual);
    }

    private void updateActivity(MinecraftClient client) {
        double x = client.player.getX();
        double y = client.player.getY();
        double z = client.player.getZ();
        float yaw = client.player.getYaw();
        float pitch = client.player.getPitch();

        if (!hasActivitySample) {
            setActivitySample(x, y, z, yaw, pitch);
            inactiveTicks = 0;
            return;
        }

        boolean active = Math.abs(x - lastX) > POSITION_EPSILON
                || Math.abs(y - lastY) > POSITION_EPSILON
                || Math.abs(z - lastZ) > POSITION_EPSILON
                || Math.abs(yaw - lastYaw) > ROTATION_EPSILON
                || Math.abs(pitch - lastPitch) > ROTATION_EPSILON;
        setActivitySample(x, y, z, yaw, pitch);

        if (active) {
            inactiveTicks = 0;
            if (automaticCheckPausedForAfk) {
                automaticCheckPausedForAfk = false;
                resetAutoScanTimer();
                debug("Activity resumed; automatic checking timer reset.");
            }
            return;
        }

        inactiveTicks++;
    }

    private void setActivitySample(double x, double y, double z, float yaw, float pitch) {
        lastX = x;
        lastY = y;
        lastZ = z;
        lastYaw = yaw;
        lastPitch = pitch;
        hasActivitySample = true;
    }

    private boolean isAfk() {
        return inactiveTicks >= AFK_THRESHOLD_TICKS;
    }

    private void startScan(MinecraftClient client, boolean manual) {
        List<String> watchedCategories = config.watchedCategories();
        if (watchedCategories.isEmpty()) {
            if (manual) {
                MineplexQueueClient.send(Text.literal("[MPQ] No watched categories yet.")
                        .formatted(Formatting.YELLOW));
            }
            return;
        }

        manualScanActive = manual;
        MineplexScanVisibility.setHiddenScanActive(config.hideScanMenus);
        plannedCategoryCount = watchedCategories.size();
        scannedCategoryCount = 0;
        currentCategory = "";
        categoriesToScan.clear();
        categoriesToScan.addAll(watchedCategories);
        missingCategories.clear();
        pendingEntries.clear();

        Optional<Integer> compassSlot = findCompassSlot(client);
        if (compassSlot.isEmpty()) {
            if (manual) {
                MineplexQueueClient.send(Text.literal("[MPQ] No compass found in your hotbar.")
                        .formatted(Formatting.YELLOW));
            } else {
                debug("No compass found in hotbar.");
            }
            manualScanActive = false;
            MineplexScanVisibility.setHiddenScanActive(false);
            return;
        }

        previousSelectedSlot = client.player.getInventory().getSelectedSlot();
        PacketAudit.beginScan(manual ? "manual" : "automatic");
        selectHotbarSlot(client, compassSlot.get());
        openCompass(client);
        transition(State.WAITING_FOR_BROWSER);
    }

    private void openNextBrowser(MinecraftClient client) {
        if (ticksInState < 2) {
            return;
        }

        openCompass(client);
        transition(State.WAITING_FOR_BROWSER);
    }

    private void waitForBrowser(MinecraftClient client) {
        if (!isHandledScreenWithTitle(client, "Game Browser")) {
            return;
        }

        while (!categoriesToScan.isEmpty()) {
            currentCategory = categoriesToScan.removeFirst();
            Optional<Slot> categorySlot = findSlotContaining(client.player.currentScreenHandler, currentCategory);
            if (categorySlot.isPresent()) {
                clickSlot(client, categorySlot.get());
                transition(State.WAITING_FOR_CATEGORY);
                return;
            }

            missingCategories.add(currentCategory);
            debug("Could not find category in compass: " + currentCategory);
        }

        finishScan(client);
    }

    private void waitForCategory(MinecraftClient client) {
        if (!(client.currentScreen instanceof HandledScreen<?>)) {
            return;
        }

        String title = client.currentScreen.getTitle().getString();
        if (title.equalsIgnoreCase("Game Browser")) {
            return;
        }

        if (!titleMatchesCategory(title, currentCategory) && ticksInState < 10) {
            return;
        }

        List<GameEntry> entries = readCategoryEntries(currentCategory, client.player.currentScreenHandler);
        if (entries.isEmpty() && ticksInState < 10) {
            return;
        }

        scannedCategoryCount++;
        pendingEntries.addAll(entries);

        if (categoriesToScan.isEmpty()) {
            finishScan(client);
            return;
        }

        closeScreen(client);
        transition(State.OPENING_NEXT_BROWSER);
    }

    private List<GameEntry> readCategoryEntries(String category, ScreenHandler handler) {
        List<GameEntry> entries = new ArrayList<>();
        for (Slot slot : handler.slots) {
            ItemStack stack = slot.getStack();
            if (stack.isEmpty()) {
                continue;
            }

            List<String> lines = extractTextLines(stack);
            GameEntryParser.parse(category, slot.id, lines).ifPresent(entries::add);
        }
        debug("Parsed " + entries.size() + " " + category + " entries.");
        return entries;
    }

    private void handleEntries(List<GameEntry> entries) {
        List<GameEntry> matchingEntries = new ArrayList<>();
        for (GameEntry entry : entries) {
            if (config.debug && manualScanActive) {
                MineplexQueueClient.send(Text.literal("[MPQ] " + entry.summary()).formatted(Formatting.GRAY));
            }

            if (config.matches(entry)) {
                matchingEntries.add(entry);
            }
        }

        if (manualScanActive) {
            MineplexQueueClient.send(Text.literal("[MPQ] Scan complete: " + entries.size()
                            + " servers across " + scannedCategoryCount + "/" + plannedCategoryCount
                            + " categories, " + matchingEntries.size() + " watched matches.")
                    .formatted(matchingEntries.isEmpty() ? Formatting.YELLOW : Formatting.GREEN));
            if (!missingCategories.isEmpty()) {
                MineplexQueueClient.send(Text.literal("[MPQ] Missing compass categories: " + String.join(", ", missingCategories))
                        .formatted(Formatting.YELLOW));
            }
        }

        if (config.notificationsEnabled && !matchingEntries.isEmpty()) {
            sendMatchNotifications(matchingEntries);
        }
    }

    private void sendMatchNotifications(List<GameEntry> entries) {
        playAlertSound(entries);
        int shown = Math.min(config.listLimit, entries.size());
        MineplexQueueClient.send(Text.literal("[MPQ] Joinable matches: " + shown + "/" + entries.size())
                .formatted(Formatting.AQUA));
        for (int index = 0; index < shown; index++) {
            sendMatchNotification(entries.get(index));
        }
        if (entries.size() > shown) {
            MineplexQueueClient.send(Text.literal("[MPQ] " + (entries.size() - shown)
                            + " more hidden by /mpq config listlimit " + config.listLimit + ".")
                    .formatted(Formatting.GRAY));
        }
    }

    private void playAlertSound(List<GameEntry> entries) {
        for (GameEntry entry : entries) {
            Optional<WatchRule> rule = config.matchingRule(entry);
            if (rule.isEmpty() || !rule.get().hasAlertSound()) {
                continue;
            }

            Identifier identifier = Identifier.tryParse(rule.get().effectiveAlertSound());
            MinecraftClient client = MinecraftClient.getInstance();
            if (identifier != null && client.player != null) {
                client.player.playSound(SoundEvent.of(identifier), 1.0F, 1.0F);
            }
            return;
        }
    }

    private void sendMatchNotification(GameEntry entry) {
        String joinCommand = config.matchingRule(entry)
                .map(rule -> entry.joinCommand(rule.effectiveJoinPrefix()))
                .orElse(entry.joinCommand());
        MutableText message = Text.literal("[MPQ] ").formatted(Formatting.AQUA)
                .append(Text.literal(entry.summary()).formatted(Formatting.WHITE))
                .append(Text.literal(" "))
                .append(action("[Join]", Formatting.GREEN, joinCommand, "Join with " + joinCommand));
        MineplexQueueClient.send(message);
    }

    private Text action(String label, Formatting color, String command, String hoverText) {
        return Text.literal(label).styled(style -> style
                .withColor(color)
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Text.literal(hoverText))));
    }

    private List<String> extractTextLines(ItemStack stack) {
        List<String> lines = new ArrayList<>();
        lines.add(stack.getName().getString());

        LoreComponent lore = stack.get(DataComponentTypes.LORE);
        if (lore != null) {
            for (Text line : lore.lines()) {
                lines.add(line.getString());
            }
        }
        return lines;
    }

    private Optional<Slot> findSlotContaining(ScreenHandler handler, String text) {
        String needle = text.toLowerCase(Locale.ROOT);
        for (Slot slot : handler.slots) {
            ItemStack stack = slot.getStack();
            if (stack.isEmpty()) {
                continue;
            }

            for (String line : extractTextLines(stack)) {
                if (line.toLowerCase(Locale.ROOT).contains(needle)) {
                    return Optional.of(slot);
                }
            }
        }
        return Optional.empty();
    }

    private Optional<Integer> findCompassSlot(MinecraftClient client) {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = client.player.getInventory().getStack(slot);
            if (stack.isOf(Items.COMPASS) || stack.getName().getString().toLowerCase(Locale.ROOT).contains("game browser")) {
                return Optional.of(slot);
            }
        }
        return Optional.empty();
    }

    private void selectHotbarSlot(MinecraftClient client, int slot) {
        if (client.player.getInventory().getSelectedSlot() == slot) {
            return;
        }
        client.player.getInventory().setSelectedSlot(slot);
    }

    private void openCompass(MinecraftClient client) {
        client.interactionManager.interactItem(client.player, Hand.MAIN_HAND);
    }

    private void clickSlot(MinecraftClient client, Slot slot) {
        client.interactionManager.clickSlot(
                client.player.currentScreenHandler.syncId,
                slot.id,
                0,
                SlotActionType.PICKUP,
                client.player
        );
    }

    private void closeScreen(MinecraftClient client) {
        if (client.player != null && client.player.currentScreenHandler != client.player.playerScreenHandler) {
            client.player.closeHandledScreen();
        }
    }

    private void restoreHotbarSlot(MinecraftClient client) {
        if (config.restoreHotbarSlot && previousSelectedSlot >= 0 && previousSelectedSlot < 9 && client.player != null) {
            selectHotbarSlot(client, previousSelectedSlot);
        }
        previousSelectedSlot = -1;
    }

    private void finishScan(MinecraftClient client) {
        closeScreen(client);
        restoreHotbarSlot(client);
        PacketAudit.endScanAfterTicks("complete", 2);
        transition(State.IDLE);
        handleEntries(pendingEntries);
        manualScanActive = false;
        MineplexScanVisibility.setHiddenScanActive(false);
        currentCategory = "";
        categoriesToScan.clear();
    }

    private boolean isHandledScreenWithTitle(MinecraftClient client, String title) {
        return client.currentScreen instanceof HandledScreen<?>
                && client.currentScreen.getTitle().getString().equalsIgnoreCase(title);
    }

    private boolean titleMatchesCategory(String title, String category) {
        String normalizedTitle = MineplexCategories.normalize(title);
        String normalizedCategory = MineplexCategories.normalize(category);
        return MineplexCategories.sameCategory(title, category)
                || normalizedTitle.contains(normalizedCategory)
                || normalizedCategory.contains(normalizedTitle);
    }

    private boolean canScanCurrentServer(MinecraftClient client) {
        String address = currentServerAddress(client);
        if (address.isBlank()) {
            return false;
        }

        if (isMineplexAddress(address)) {
            return MineplexLobbyTracker.isInLobby();
        }

        return config.privateTestServer;
    }

    private String scanBlockReason(MinecraftClient client) {
        String address = currentServerAddress(client);
        if (address.isBlank()) {
            return "[MPQ] Scan skipped. Join a Mineplex Lobby-# server first.";
        }

        if (!isMineplexAddress(address)) {
            return "[MPQ] Scan skipped. This does not look like Mineplex. For private testing, use /mpq admin testserver on confirm.";
        }

        String serverName = MineplexLobbyTracker.currentServerLabel();
        if ("unknown".equals(serverName)) {
            return "[MPQ] Scan skipped. MPQ has not seen a Lobby-# chat line yet. Run /sv once in the lobby, then scan again.";
        }

        return "[MPQ] Scan skipped. Current Mineplex server looks like " + serverName + ", not Lobby-#.";
    }

    private String currentServerAddress(MinecraftClient client) {
        if (client.getCurrentServerEntry() == null) {
            return "";
        }
        String address = client.getCurrentServerEntry().address;
        return address == null ? "" : address;
    }

    private boolean isMineplexAddress(String address) {
        return address.toLowerCase(Locale.ROOT).contains("mineplex");
    }

    private void abort(MinecraftClient client, String reason) {
        closeScreen(client);
        restoreHotbarSlot(client);
        PacketAudit.endScan("aborted");
        manualScanActive = false;
        MineplexScanVisibility.setHiddenScanActive(false);
        transition(State.IDLE);
        MineplexQueueClient.send(Text.literal("[MPQ] " + reason).formatted(Formatting.YELLOW));
    }

    private void resetIfActive(MinecraftClient client) {
        if (state != State.IDLE) {
            closeScreen(client);
            restoreHotbarSlot(client);
            PacketAudit.endScan("reset");
            transition(State.IDLE);
        }
        manualScanRequested = false;
        manualScanActive = false;
        hasActivitySample = false;
        automaticCheckPausedForAfk = false;
        inactiveTicks = 0;
        MineplexScanVisibility.setHiddenScanActive(false);
        categoriesToScan.clear();
        resetAutoScanTimer();
    }

    private void transition(State next) {
        state = next;
        ticksInState = 0;
    }

    private void debug(String message) {
        if (config.debug) {
            MineplexQueueClient.LOGGER.info(message);
            if (manualScanActive) {
                MineplexQueueClient.send(Text.literal("[MPQ] " + message).formatted(Formatting.GRAY));
            }
        }
    }

    private String activeScanLabel() {
        return currentCategory.isBlank() ? "the compass" : currentCategory;
    }

    private enum State {
        IDLE,
        OPENING_NEXT_BROWSER,
        WAITING_FOR_BROWSER,
        WAITING_FOR_CATEGORY
    }
}

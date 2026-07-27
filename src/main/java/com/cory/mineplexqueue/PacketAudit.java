package com.cory.mineplexqueue;

import net.minecraft.network.packet.Packet;

import java.util.LinkedHashMap;
import java.util.Map;

public final class PacketAudit {
    private static boolean active;
    private static long scanId;
    private static long startedAtNanos;
    private static final Map<String, Integer> packetCounts = new LinkedHashMap<>();
    private static String pendingEndReason = "";
    private static int pendingEndTicks;

    private PacketAudit() {
    }

    static void beginScan(String label) {
        if (!MineplexQueueClient.isPacketAuditEnabled()) {
            return;
        }
        active = true;
        startedAtNanos = System.nanoTime();
        scanId++;
        packetCounts.clear();
        pendingEndReason = "";
        pendingEndTicks = 0;
        MineplexQueueClient.LOGGER.info("[MPQ PacketAudit] scan #{} started ({})", scanId, label);
    }

    static void endScan(String reason) {
        endScanAfterTicks(reason, 0);
    }

    static void endScanAfterTicks(String reason, int ticks) {
        if (!active) {
            return;
        }
        if (ticks > 0) {
            pendingEndReason = reason;
            pendingEndTicks = ticks;
            return;
        }

        finishScan(reason);
    }

    static void tick() {
        if (!active || pendingEndReason.isBlank()) {
            return;
        }

        pendingEndTicks--;
        if (pendingEndTicks <= 0) {
            finishScan(pendingEndReason);
        }
    }

    private static void finishScan(String reason) {
        long elapsedMs = (System.nanoTime() - startedAtNanos) / 1_000_000L;
        MineplexQueueClient.LOGGER.info("[MPQ PacketAudit] scan #{} ended: {} ({} ms), packets: {}",
                scanId,
                reason,
                elapsedMs,
                summary());
        active = false;
        pendingEndReason = "";
        pendingEndTicks = 0;
    }

    public static void logOutgoing(Packet<?> packet) {
        if (!active || !MineplexQueueClient.isPacketAuditEnabled() || packet == null) {
            return;
        }
        String packetName = packet.getClass().getName();
        if (!isInteresting(packetName)) {
            return;
        }

        String shortName = shortName(packetName);
        packetCounts.merge(shortName, 1, Integer::sum);
        MineplexQueueClient.LOGGER.info("[MPQ PacketAudit] scan #{} OUT {}", scanId, shortName);
    }

    private static boolean isInteresting(String packetName) {
        return packetName.endsWith("ServerboundSetCarriedItemPacket")
                || packetName.endsWith("ServerboundUseItemPacket")
                || packetName.endsWith("ServerboundContainerClickPacket")
                || packetName.endsWith("ServerboundContainerClosePacket");
    }

    private static String shortName(String packetName) {
        int lastDot = packetName.lastIndexOf('.');
        return lastDot >= 0 ? packetName.substring(lastDot + 1) : packetName;
    }

    private static String summary() {
        if (packetCounts.isEmpty()) {
            return "none";
        }

        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, Integer> entry : packetCounts.entrySet()) {
            if (!builder.isEmpty()) {
                builder.append(", ");
            }
            builder.append(entry.getKey()).append("=").append(entry.getValue());
        }
        return builder.toString();
    }
}

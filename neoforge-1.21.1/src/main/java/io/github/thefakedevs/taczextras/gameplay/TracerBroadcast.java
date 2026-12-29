package io.github.thefakedevs.taczextras.gameplay;

import io.github.thefakedevs.taczextras.network.TracerSegments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TracerBroadcast {
    private static final double RANGE_SQUARED = TracerSegments.MAX_RANGE * TracerSegments.MAX_RANGE;
    // Both producers and the flush run on the server thread.
    private static final Map<ServerLevel, Map<ServerPlayer, List<TracerSegments.Segment>>> PENDING = new HashMap<>();

    private TracerBroadcast() {}

    public static boolean supported(ServerPlayer player) {
        return player.connection != null && !player.hasDisconnected() && player.connection.hasChannel(TracerSegments.TYPE);
    }

    public static void queue(ServerPlayer player, TracerSegments.Segment segment) {
        if (player.distanceToSqr(segment.start()) > RANGE_SQUARED) return;

        var players = PENDING.computeIfAbsent(player.serverLevel(), level -> new HashMap<>());
        var segments = players.computeIfAbsent(player, owner -> new ArrayList<>());
        if (segments.size() < TracerSegments.MAX_SEGMENTS) {
            segments.add(segment);
        }
    }

    public static void flush(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var players = PENDING.remove(level);
        if (players == null) return;
        players.forEach((player, segments) -> {
            if (player.serverLevel() == level && supported(player)) {
                PacketDistributor.sendToPlayer(player, new TracerSegments(level.dimension().location(), segments));
            }
        });
    }
}

package io.github.thefakedevs.taczextras.gameplay;

import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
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
    // Third-person cameras may sit several blocks behind the entity's eye position.
    private static final double SEND_RANGE = TracerSegments.MAX_RANGE + 8;
    private static final double RANGE_SQUARED = SEND_RANGE * SEND_RANGE;
    // Both producers and the flush run on the server thread.
    private static final Map<ServerLevel, Map<ServerPlayer, Batch>> PENDING = new HashMap<>();

    private record Batch(List<TracerSegments.Segment> own, List<TracerSegments.Segment> observed) {
        Batch() { this(new ArrayList<>(), new ArrayList<>()); }

        void add(TracerSegments.Segment segment) {
            var list = segment.ownShot() ? own : observed;
            if (list.size() < TracerSegments.MAX_SEGMENTS) list.add(segment);
        }

        List<TracerSegments.Segment> forNearbyChannel() {
            int count = Math.min(observed.size(), TracerSegments.MAX_SEGMENTS - own.size());
            if (count == 0) return own;
            var combined = new ArrayList<TracerSegments.Segment>(own.size() + count);
            combined.addAll(own);
            combined.addAll(observed.subList(0, count));
            return combined;
        }
    }

    private TracerBroadcast() {}

    private static boolean connected(ServerPlayer player) {
        return player.connection != null && player.connection.isAcceptingMessages();
    }

    public static void queue(ServerLevel level, ServerPlayer shooter, TracerSegments.Segment segment) {
        boolean sendOwn = TaczExtrasConfig.COMMON.sendShooterTracers.get();
        boolean sendObserved = TaczExtrasConfig.COMMON.sendObserverTracers.get();
        if (sendOwn && shooter != null && connected(shooter)
                && (shooter.connection.hasChannel(TracerSegments.Nearby.TYPE)
                    || shooter.connection.hasChannel(TracerSegments.TYPE))) {
            queueFor(level, shooter, segment);
        }
        if (!sendObserved) return;
        var observed = new TracerSegments.Segment(segment.entityId(), segment.step(), segment.start(), segment.end(),
                segment.style(), 0, false);
        for (ServerPlayer observer : level.players()) {
            if (observer != shooter && connected(observer) && observer.connection.hasChannel(TracerSegments.Nearby.TYPE)) {
                queueFor(level, observer, observed);
            }
        }
    }

    private static void queueFor(ServerLevel level, ServerPlayer player, TracerSegments.Segment segment) {
        if (TracerGeometry.distanceSquared(player.getCamera().getEyePosition(), segment.start(), segment.end())
                > RANGE_SQUARED) return;
        PENDING.computeIfAbsent(level, key -> new HashMap<>())
                .computeIfAbsent(player, key -> new Batch()).add(segment);
    }

    public static void flush(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var players = PENDING.remove(level);
        if (players == null) return;
        players.forEach((player, batch) -> {
            if (player.serverLevel() != level || !connected(player)) return;
            var dimension = level.dimension().location();
            if (player.connection.hasChannel(TracerSegments.Nearby.TYPE)) {
                PacketDistributor.sendToPlayer(player, new TracerSegments.Nearby(
                        new TracerSegments(dimension, batch.forNearbyChannel())));
            } else if (!batch.own().isEmpty() && player.connection.hasChannel(TracerSegments.TYPE)) {
                PacketDistributor.sendToPlayer(player, new TracerSegments(dimension, batch.own()));
            }
        });
    }
}

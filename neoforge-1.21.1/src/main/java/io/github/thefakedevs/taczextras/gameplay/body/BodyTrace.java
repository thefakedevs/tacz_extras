package io.github.thefakedevs.taczextras.gameplay.body;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

public final class BodyTrace {
    private BodyTrace() {}

    // Keep the pose on exactly the box selected by the gun mod's latency compensation.
    // No second player cache, no client-provided hit information and no changes to the entity AABB.
    private static final class Snapshot extends AABB {
        final PlayerBody body;

        Snapshot(AABB box, PlayerBody body) {
            super(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
            this.body = body;
        }

        @Override public AABB expandTowards(double x, double y, double z) {
            return new Snapshot(super.expandTowards(x, y, z), body);
        }

        @Override public AABB move(double x, double y, double z) {
            return new Snapshot(super.move(x, y, z), body);
        }
    }

    public static AABB remember(AABB box, Player player) {
        PlayerBody body = PlayerBody.forHits(player);
        // A seated history sample must never be treated as a fresh standing pose after dismount.
        return body == null && !player.isPassenger() ? box : new Snapshot(box, body);
    }

    public static boolean hasSnapshot(AABB box) {
        return box instanceof Snapshot;
    }

    public static AABB restore(AABB corrected, AABB saved) {
        return saved instanceof Snapshot snap ? new Snapshot(corrected, snap.body) : corrected;
    }

    public static PlayerBody forShot(Entity target, AABB box) {
        // Keep both seating transitions on the original mod's collision path.
        if (!(target instanceof Player player) || player.isPassenger()) return null;
        if (box instanceof Snapshot snapshot) return snapshot.body != null && snapshot.body.enabled() ? snapshot.body : null;
        if (PlayerBody.downed(player)) return PlayerBody.prone(player);
        // When looking at an unmodified old box, don't project a new pose onto another pose's history.
        double height = box.getYsize() / player.getScale();
        Pose pose = player.getPose();
        if (pose == Pose.STANDING && height < 1.79) return null;
        if (pose == Pose.CROUCHING && (height < 1.49 || height >= 1.79)) return null;
        if (pose == Pose.SWIMMING && height > 1) return null;
        return PlayerBody.forHits(player);
    }
}

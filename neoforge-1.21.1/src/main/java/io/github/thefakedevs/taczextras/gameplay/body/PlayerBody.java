package io.github.thefakedevs.taczextras.gameplay.body;

import com.atsuishio.superbwarfare.item.gun.GunItem;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.stream.IntStream;

/** A pose in player space. Local +Z points forward, +Y points up. */
public final class PlayerBody {
    private final float yaw;
    private final float scale;
    private final Stance stance;
    private final Frame frame;
    private List<Box> boxes;

    interface Frame {
        List<Box> build(Stance stance);
    }

    PlayerBody(float yaw, float scale, Stance stance, Frame frame) {
        this.yaw = yaw;
        this.scale = scale;
        this.stance = stance;
        this.frame = frame;
    }

    public float yaw() { return yaw; }
    public float scale() { return scale; }
    public Stance stance() { return stance; }
    public boolean standing() { return frame instanceof StandingBody.Frame f && !f.crouching(); }
    public boolean crouching() { return frame instanceof StandingBody.Frame f && f.crouching(); }

    // Both mods remember every player's pose each tick. Build animated cuboids only if
    // this particular historical sample is actually queried. The frame holds no player reference.
    public List<Box> boxes() {
        if (boxes == null) boxes = frame.build(stance);
        return boxes;
    }

    public enum Part { HEAD, TORSO, ARM, LEG }
    public enum Stance { FREE, RIFLE, PISTOL, SBW }

    public record Hit(Vec3 location, Part part) {
        public boolean head() { return part == Part.HEAD; }
        public boolean leg() { return part == Part.LEG; }
    }

    /** Local rotations are applied around the centre of each skin cuboid. */
    public static final class Box {
        public final Part part;
        public final Vec3 centre;
        public final AABB bounds;
        private final Quaternionf rotation;
        private final Vec3 right, up, forward;

        Box(Part part, Vec3 joint, Vec3 offset, AABB bounds, Quaternionf orientation) {
            this.part = part;
            this.bounds = bounds;
            rotation = orientation;
            right = axis(new Vector3f(1, 0, 0));
            up = axis(new Vector3f(0, 1, 0));
            forward = axis(new Vector3f(0, 0, 1));
            centre = joint.add(right.scale(offset.x)).add(up.scale(offset.y)).add(forward.scale(offset.z));
        }

        private Box(Part part, double x, double y, double z, double w, double h, double length,
                    float yaw, float pitch) {
            this(part, x, y, z, w, h, length, yaw, pitch, 0);
        }

        private Box(Part part, double x, double y, double z, double w, double h, double length,
                    float yaw, float pitch, float roll) {
            this(part, x, y, z, w, h, length, yaw, pitch, roll, 0);
        }

        private Box(Part part, double x, double y, double z, double w, double h, double length,
                    float yaw, float pitch, float roll, float aim) {
            this.part = part;
            this.bounds = AABB.ofSize(Vec3.ZERO, w, h, length);
            rotation = new Quaternionf().rotationYXZ((float) Math.toRadians(-yaw),
                    (float) Math.toRadians(pitch), (float) Math.toRadians(roll));
            Vec3 offset = new Vec3(x, y, z);
            if (aim != 0) {
                // Rotate at the neck or shoulder joint, not through the middle of the cuboid.
                Vector3f pivot = part == Part.HEAD ? new Vector3f(0, .234375f, 0) : new Vector3f(0, 0, .234375f);
                Vec3 before = axis(new Vector3f(pivot));
                rotation.rotateX((float) Math.toRadians(aim));
                offset = offset.add(axis(pivot).subtract(before));
            }
            centre = offset;
            right = axis(new Vector3f(1, 0, 0));
            up = axis(new Vector3f(0, 1, 0));
            forward = axis(new Vector3f(0, 0, 1));
        }

        private Box(Box box, Vec3 offset) {
            part = box.part;
            centre = box.centre.add(offset);
            bounds = box.bounds;
            rotation = box.rotation;
            right = box.right;
            up = box.up;
            forward = box.forward;
        }

        public Quaternionf rotation() { return new Quaternionf(rotation); }

        private Vec3 axis(Vector3f v) {
            rotation.transform(v);
            return new Vec3(v.x, v.y, v.z);
        }

        private Vec3 local(Vec3 p) {
            Vec3 relative = p.subtract(centre);
            return new Vec3(relative.dot(right), relative.dot(up), relative.dot(forward));
        }
    }

    // Measured with the 1.21.1 renderer, including the 0.9375 skin scale. Ignore clothes and weapon geometry.
    private static final int PHASE_STEPS = 24;
    private static final List<List<Box>> EMPTY = IntStream.rangeClosed(-PHASE_STEPS, PHASE_STEPS)
            .mapToObj(PlayerBody::unarmed).toList();

    // Same opposing leg rotations as HumanoidModel while crawling. Use the existing
    // walk phase instead of wall time. Cache poses so bullets never construct boxes.
    private static List<Box> unarmed(int phase) {
        double bend = .3 * phase / PHASE_STEPS;
        double dz = .3515 * Math.cos(bend), dy = .3515 * Math.sin(bend);
        float degrees = (float) Math.toDegrees(bend);
        return List.of(
            new Box(Part.HEAD,  0, .466, .572, .469, .469, .469, 0, 45),
            new Box(Part.TORSO, 0, .300, .055, .469, .234, .703, 0, 0),
            new Box(Part.ARM, -.322, .300, .525, .176, .234, .703, 0, 0),
            new Box(Part.ARM,  .322, .300, .525, .176, .234, .703, 0, 0),
            new Box(Part.LEG, -.117, .300 + dy, -.296 - dz, .234, .234, .703, 0, degrees),
            new Box(Part.LEG,  .117, .300 - dy, -.296 - dz, .234, .234, .703, 0, -degrees));
    }

    private static final List<List<Box>> RIFLE = IntStream.rangeClosed(-90, 90)
            .mapToObj(angle -> gun(angle, false)).toList();
    private static final List<List<Box>> PISTOL = IntStream.rangeClosed(-90, 90)
            .mapToObj(angle -> gun(angle, true)).toList();
    private static final List<List<Box>> SBW = EMPTY.stream().map(base -> List.of(
            new Box(Part.HEAD, 0, .535, .407, .469, .469, .469, 0, 0),
            base.get(1),
            new Box(Part.ARM, -.205, .300, .525, .176, .234, .703, 0, 0),
            new Box(Part.ARM, .084, .300, .508, .176, .234, .703, 30, 0),
            base.get(4), base.get(5))).toList();

    private static List<Box> gun(int aim, boolean pistol) {
        return List.of(
                new Box(Part.HEAD, 0, .404, .458, .469, .469, .469, 0, 12.5f, 0, aim),
                new Box(Part.TORSO, -.002, .127, .058, .469, .234, .703, 0, -7.5f, -16),
                new Box(Part.ARM, -.203, .123, .561, .176, .234, .703, 0, -.1f, 0, aim),
                pistol ? new Box(Part.ARM, -.014, .076, .638, .176, .234, .703, 41.27f, -2.52f, 3.32f, aim)
                        : new Box(Part.ARM, -.012, .116, .927, .176, .234, .703, 41.86f, -12.5f, 3.4f, aim),
                new Box(Part.LEG, -.074, .078, -.610, .234, .234, .703, 25.46f, -8.2f, -66.35f),
                new Box(Part.LEG, .150, .067, -.640, .234, .234, .703, .78f, -10.97f, 4.08f));
    }

    public static boolean proneEnabled() {
        return TaczExtrasConfig.SERVER_SPEC.isLoaded() && TaczExtrasConfig.PRONE_BODY.get();
    }

    public static boolean standingEnabled() {
        return TaczExtrasConfig.SERVER_SPEC.isLoaded() && TaczExtrasConfig.STANDING_BODY.get();
    }

    public static boolean crouchingEnabled() {
        return TaczExtrasConfig.SERVER_SPEC.isLoaded() && TaczExtrasConfig.CROUCHING_BODY.get();
    }

    public boolean enabled() {
        if (frame instanceof StandingBody.Frame f) return f.crouching() ? crouchingEnabled() : standingEnabled();
        return proneEnabled();
    }

    // PlayerRevive marks the knock-out immediately, before its next pose update.
    // Only read this marker. PlayerRevive alone controls the pose and its reset.
    static boolean downed(Player player) {
        return !player.level().isClientSide && player.getPersistentData().getBoolean("playerrevive:bleeding");
    }

    public static boolean isProne(Player player) {
        return (player.getPose() == Pose.SWIMMING || downed(player)) && !player.isSwimming() && !player.isInWater()
                && !player.isPassenger() && !player.isFallFlying() && !player.isAutoSpinAttack()
                && !player.isSpectator() && player.isAlive()
                && (!player.noPhysics || (player.level().isClientSide && !player.isLocalPlayer())) && proneEnabled();
    }

    static Stance stance(Player player) {
        var stack = player.getMainHandItem();
        if (stack.getItem() instanceof IGun gun) {
            boolean pistol = TimelessAPI.getCommonGunIndex(gun.getGunId(stack))
                    .map(index -> "pistol".equals(index.getType())).orElse(false);
            return pistol ? Stance.PISTOL : Stance.RIFLE;
        }
        return net.neoforged.fml.ModList.get().isLoaded("superbwarfare") && stack.getItem() instanceof GunItem
                ? Stance.SBW : Stance.FREE;
    }

    private static PlayerBody horizontal(Player player, float partialTick) {
        Stance stance = stance(player);
        var gait = StandingBody.gait(player);
        float yaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float head = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot);
        float turn = Mth.wrapDegrees(head - yaw);
        if (stance == Stance.PISTOL || stance == Stance.RIFLE) {
            // Read the gun animator's existing turn, without clamping the player or the camera.
            turn = Mth.clamp(turn, -85, 85);
            int angle = Math.clamp(Math.round(Mth.lerp(partialTick, player.xRotO, player.getXRot())), -90, 90);
            boolean aiming = IGunOperator.fromLivingEntity(player).getSynAimingProgress() >= .5f;
            float phase = gait.crawling() ? gait.phase(player, partialTick) : -1;
            return new PlayerBody(yaw + turn, player.getScale(), stance, new GunFrame(angle, phase, aiming, turn));
        }
        float position = gait.walk(player).position(partialTick);
        return new PlayerBody(yaw, player.getScale(), stance, new SwimFrame(position, turn));
    }

    private record SwimFrame(float position, float turn) implements Frame {
        @Override public List<Box> build(Stance stance) {
            int phase = (int) Math.round(PHASE_STEPS * Math.cos(position / 3.0)) + PHASE_STEPS;
            return stance == Stance.SBW ? SBW.get(phase) : CrawlBody.free(EMPTY.get(phase), position, turn);
        }
    }

    private record GunFrame(int angle, float phase, boolean aiming, float turn) implements Frame {
        @Override public List<Box> build(Stance stance) {
            List<Box> pose = pose(stance);
            if (Math.abs(turn) < .001f) return pose;
            // TaCZ rotates its prone model about the hips, roughly 0.30 blocks behind
            // the vanilla origin. Express the pivot correction in gun-local axes only.
            double radians = Math.toRadians(turn);
            Vec3 offset = new Vec3(-.30 * Math.sin(radians), 0, .30 * (1 - Math.cos(radians)));
            return pose.stream().map(box -> new Box(box, offset)).toList();
        }

        private List<Box> pose(Stance stance) {
            boolean pistol = stance == Stance.PISTOL;
            if (phase >= 0 && !aiming) return CrawlBody.gun(phase, angle, pistol);
            var rest = (pistol ? PISTOL : RIFLE).get(angle + 90);
            if (!aiming) return rest;
            return List.of(
                    new Box(Part.HEAD, -.041, .400, .457, .469, .469, .469, 0, 12.5f, 10, angle),
                    rest.get(1),
                    new Box(Part.ARM, pistol ? -.192 : -.251, pistol ? .130 : .066, pistol ? .678 : .619,
                            .176, .234, .703, .38f, -.1f, -15, angle),
                    new Box(Part.ARM, -.013, .086, pistol ? .661 : .895, .176, .234, .703, 41.5f, -6.5f, 3.34f, angle),
                    rest.get(4), rest.get(5));
        }
    }

    public static PlayerBody prone(Player player) {
        return prone(player, 1);
    }

    private static PlayerBody prone(Player player, float partialTick) {
        if (!isProne(player)) return null;
        return horizontal(player, partialTick);
    }

    public static PlayerBody forHits(Player player) {
        return forHits(player, 1);
    }

    public static PlayerBody forHits(Player player, float partialTick) {
        Pose pose = player.getPose();
        if (downed(player) || (pose != Pose.STANDING && pose != Pose.CROUCHING)) return prone(player, partialTick);
        if (pose == Pose.CROUCHING ? !crouchingEnabled() : !standingEnabled()) return null;
        if (player.isPassenger() || player.isSpectator() || !player.isAlive()
                || player.isSwimming() || player.isFallFlying() || player.isAutoSpinAttack()
                || (player.noPhysics && (!player.level().isClientSide || player.isLocalPlayer()))) return null;
        return StandingBody.create(player, stance(player), partialTick);
    }

    public boolean armed() { return stance != Stance.FREE; }

    private Vec3 local(Vec3 relative, double sin, double cos) {
        return new Vec3((cos * relative.x + sin * relative.z) / scale, relative.y / scale,
                (cos * relative.z - sin * relative.x) / scale);
    }

    /** Return the first body part actually crossed by the finite segment. Never use empty corners of its hull. */
    public Hit clip(Vec3 feet, Vec3 from, Vec3 to, double margin) {
        double radians = Math.toRadians(yaw), sin = Math.sin(radians), cos = Math.cos(radians);
        Vec3 start = local(from.subtract(feet), sin, cos);
        Vec3 end = local(to.subtract(feet), sin, cos);
        double lengthSq = start.distanceToSqr(end);
        double nearest = Double.POSITIVE_INFINITY;
        Part part = null;
        for (Box box : boxes()) {
            AABB bounds = margin == 0 ? box.bounds : box.bounds.inflate(margin / scale);
            Vec3 a = box.local(start);
            if (bounds.contains(a)) return new Hit(from, box.part);
            if (lengthSq == 0) continue;
            Vec3 point = bounds.clip(a, box.local(end)).orElse(null);
            if (point == null) continue;
            double distance = point.distanceToSqr(a);
            if (distance < nearest) {
                part = box.part;
                nearest = distance;
            }
        }
        return part == null ? null : new Hit(from.lerp(to, Math.sqrt(nearest / lengthSq)), part);
    }
}

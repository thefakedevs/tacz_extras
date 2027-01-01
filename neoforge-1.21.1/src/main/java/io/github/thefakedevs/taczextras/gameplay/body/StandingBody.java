package io.github.thefakedevs.taczextras.gameplay.body;

import com.google.common.collect.MapMaker;
import com.google.common.collect.Iterables;
import com.mojang.authlib.properties.Property;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody.Box;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody.Part;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody.Stance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.WalkAnimationState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Quaternionf;

import java.util.List;
import java.util.Map;

/** Server-side model of the visible player. Only player state is read, never client-supplied hit data. */
public final class StandingBody {
    private StandingBody() {}

    static final int CROUCH_WALK = 4;

    // Sample existing movement after the tick. No Player/Entity mixin, packets or pose writes.
    // Entity.equals uses the numeric ID, which is shared by the client and integrated
    // server. MapMaker's weak keys compare by identity and keep their timelines separate.
    private static final Map<Player, Gait> MOTION = new MapMaker().weakKeys().makeMap();

    public static Gait gait(Player player) {
        return MOTION.computeIfAbsent(player, ignored -> new Gait());
    }

    public static void sampleMotion(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (PlayerBody.standingEnabled() || PlayerBody.proneEnabled() || PlayerBody.crouchingEnabled()) gait(player).tick(player);
    }

    // The gun animator uses a fixed-duration step cycle rather than Minecraft's distance phase.
    // Track the transition from the actor's own movement. No pose messages from the shooter.
    public static final class Gait {
        private final WalkAnimationState travel = new WalkAnimationState();
        private double x, z;
        private int lastTick = Integer.MIN_VALUE;
        private Property profileSkin;
        private CrouchingBody.Arms profileArms;

        private CrouchingBody.Arms arms(Player p) {
            var profile = p.getGameProfile();
            var skin = Iterables.getFirst(profile.getProperties().get("textures"), null);
            if (profileArms == null || profileSkin != skin) {
                profileSkin = skin;
                profileArms = CrouchingBody.Arms.of(profile.getId(), skin);
            }
            return profileArms;
        }

        private int started;
        private int mode;
        private int sprintTick = Integer.MIN_VALUE;

        public void tick(Player p) {
            // ServerPlayer.walkAnimation stays at zero for movement from a network connection.
            // Follow accepted positions once per tick, without changing the actor's own animation.
            if (!p.level().isClientSide && lastTick != p.tickCount) {
                double distance = lastTick == p.tickCount - 1 ? Math.hypot(p.getX() - x, p.getZ() - z) : 0;
                x = p.getX();
                z = p.getZ();
                lastTick = p.tickCount;
                // Initial placement and sudden position corrections are not walking steps.
                float target = p.tickCount < 3 || p.isPassenger() || distance > .8
                        ? 0 : (float) Math.min(1, distance * 4);
                travel.update(target, .4f);
            }
            boolean prone = p.getPose() == Pose.SWIMMING && PlayerBody.isProne(p);
            boolean crouching = p.getPose() == Pose.CROUCHING && PlayerBody.crouchingEnabled();
            if (!(p.getMainHandItem().getItem() instanceof IGun)
                    || !(prone || crouching || (p.getPose() == Pose.STANDING && PlayerBody.standingEnabled()))) {
                mode = 0;
                return;
            }
            if (!prone && !crouching && p.isSprinting()) sprintTick = p.tickCount;
            boolean moving = walk(p).speed() > .05f;
            int current;
            if (prone) current = moving ? 3 : 0;
            else if (crouching) current = moving ? CROUCH_WALK : 0;
            else current = sprintTick >= p.tickCount - 1 ? 2 : moving ? 1 : 0;
            if (mode != current) {
                mode = current;
                started = p.tickCount;
            }
        }

        WalkAnimationState walk(Player p) {
            return p.level().isClientSide ? p.walkAnimation : travel;
        }

        public float speed(Player p) { return walk(p).speed(); }

        boolean crawling() { return mode == 3; }

        public float phase(Player p, float partialTick) {
            if (mode == 0) return 0;
            // The crouched step starts at frame zero. The other clips advance on entry.
            if (mode == CROUCH_WALK) return Mth.positiveModulo(p.tickCount - started + partialTick, 20f);
            return Mth.positiveModulo(p.tickCount - started + 1 + partialTick, mode == 3 ? 16f : mode == 2 ? 12f : 14f);
        }
    }

    // Dimensions and pivot offsets in blocks, using the renderer's 15/16 player scale.
    static final double PIXEL = .9375 / 16;
    static final AABB HEAD = size(8, 8, 8);
    static final AABB CHEST = size(8, 12, 4);
    static final AABB ARM = size(3, 12, 4);
    static final AABB LEG = size(4, 12, 4);
    static final Vec3 NECK = new Vec3(0, 4 * PIXEL, 0);
    static final Vec3 DOWN = new Vec3(0, -6 * PIXEL, 0);
    static final Vec3 RIGHT = new Vec3(-.5 * PIXEL, -4 * PIXEL, 0);
    static final Vec3 LEFT = new Vec3(.5 * PIXEL, -4 * PIXEL, 0);
    private static final Vec3 SHOULDERS = new Vec3(0, 1.40719, 0);
    private static final Vec3 RIGHT_SHOULDER = new Vec3(-5 * PIXEL, 1.29, 0);
    private static final Vec3 LEFT_SHOULDER = new Vec3(5 * PIXEL, 1.29, 0);
    private static final Vec3 RIGHT_HIP = new Vec3(-1.9 * PIXEL, .70406, 0);
    private static final Vec3 LEFT_HIP = new Vec3(1.9 * PIXEL, .70406, 0);
    private static final Box STRAIGHT = new Box(Part.TORSO, SHOULDERS, DOWN, CHEST, new Quaternionf());

    static AABB size(int x, int y, int z) {
        return AABB.ofSize(Vec3.ZERO, PIXEL * x, PIXEL * y, PIXEL * z);
    }

    static Quaternionf degrees(float z, float y, float x) {
        return new Quaternionf().rotationZYX(z * Mth.DEG_TO_RAD, y * Mth.DEG_TO_RAD, x * Mth.DEG_TO_RAD);
    }

    static PlayerBody create(Player player, Stance stance, float partialTick) {
        float yaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float head = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot);
        float turn = Mth.wrapDegrees(head - yaw);
        float pitch = Mth.clamp(Mth.lerp(partialTick, player.xRotO, player.getXRot()), -90, 90);
        boolean crouching = player.getPose() == Pose.CROUCHING;
        var gait = gait(player);
        // Either weapon can request its historical snapshot before the normal
        // post-tick sampler. Use this tick's accepted displacement in that case.
        // Gait.tick advances travel at most once per server tick.
        if (crouching && !player.level().isClientSide && gait.lastTick != player.tickCount) gait.tick(player);
        var walk = gait.walk(player);
        float speed = Math.min(1, walk.speed(partialTick));
        float step = Mth.cos(walk.position(partialTick) * .6662f) * speed;
        int mode = 0;
        float phase = 0;
        boolean aiming = false;
        if (stance == Stance.RIFLE || stance == Stance.PISTOL) {
            // The TaCZ animator rotates the whole upper and lower rig with the head, up to 85 degrees.
            yaw += Mth.clamp(turn, -85, 85);
            phase = gait.phase(player, partialTick);
            // A pose can change between motion sampling and the next shot.
            if (crouching ? gait.mode == CROUCH_WALK : gait.mode == 1 || gait.mode == 2) mode = gait.mode;
            aiming = IGunOperator.fromLivingEntity(player).getSynAimingProgress() >= .5f;
        }
        boolean mainRight = player.getMainArm() == HumanoidArm.RIGHT;
        boolean main = !player.getMainHandItem().isEmpty(), off = !player.getOffhandItem().isEmpty();
        return new PlayerBody(yaw, player.getScale(), stance, new Frame(turn, pitch, step,
                player.tickCount + partialTick, mainRight ? main : off, mainRight ? off : main,
                mode, phase, aiming, crouching, crouching ? gait.arms(player) : null));
    }

    record Frame(float turn, float pitch, float step, float age, boolean holdsRight, boolean holdsLeft,
                 int mode, float phase, boolean aiming, boolean crouching, CrouchingBody.Arms arms) implements PlayerBody.Frame {
        @Override public List<Box> build(Stance stance) {
            if (crouching) return CrouchingBody.build(this, stance);
            if (stance == Stance.RIFLE || stance == Stance.PISTOL)
                return gun(pitch, stance == Stance.PISTOL, mode, phase, aiming);
            return ordinary(stance, turn, pitch, step, age, holdsRight, holdsLeft);
        }
    }

    private static List<Box> ordinary(Stance stance, float turn, float pitch, float step,
                                      float age, boolean holdsRight, boolean holdsLeft) {
        // Vanilla and SBW turn the head independently, and animate the two legs in opposite phases.
        float look = -turn * Mth.DEG_TO_RAD, tilt = pitch * Mth.DEG_TO_RAD;
        var head = new Box(Part.HEAD, SHOULDERS, NECK, HEAD, new Quaternionf().rotationYXZ(look, tilt, 0));
        float bob = Mth.cos(age * .09f) * .05f + .05f;
        float swing = Mth.sin(age * .067f) * .05f;
        Quaternionf right, left;
        if (stance == Stance.SBW) {
            right = new Quaternionf().rotationZYX(-bob, look + .1f, tilt - Mth.HALF_PI + swing);
            left = new Quaternionf().rotationZYX(bob, look - .5f, tilt - Mth.HALF_PI - swing);
        } else {
            float r = holdsRight ? -.5f * step - Mth.PI / 10 : -step;
            float l = holdsLeft ? .5f * step - Mth.PI / 10 : step;
            right = new Quaternionf().rotationZYX(-bob, 0, r + swing);
            left = new Quaternionf().rotationZYX(bob, 0, l - swing);
        }
        return List.of(head, STRAIGHT,
                new Box(Part.ARM, RIGHT_SHOULDER, RIGHT, ARM, right),
                new Box(Part.ARM, LEFT_SHOULDER, LEFT, ARM, left),
                new Box(Part.LEG, RIGHT_HIP, DOWN, LEG, new Quaternionf().rotationZYX(-.005f, -.005f, 1.4f * step)),
                new Box(Part.LEG, LEFT_HIP, DOWN, LEG, new Quaternionf().rotationZYX(.005f, .005f, -1.4f * step)));
    }

    // Measured shoulder, neck and hip pivots for the two standard TaCZ player animations.
    private static final Box RIFLE_TORSO = new Box(Part.TORSO, new Vec3(0, 1.37654, .05859),
            DOWN, CHEST, degrees(-4.94f, -44.51f, 10.55f));
    private static final Box PISTOL_TORSO = new Box(Part.TORSO, new Vec3(0, 1.37654, .05859),
            DOWN, CHEST, degrees(-1.39f, -27.25f, 8.44f));
    private static final Box RIFLE_RIGHT_LEG = new Box(Part.LEG, new Vec3(-.11836, .70223, -.11462),
            DOWN, LEG, degrees(-2.19f, -4.11f, 17.92f));
    private static final Box RIFLE_LEFT_LEG = new Box(Part.LEG, new Vec3(.13037, .70406, .16553),
            DOWN, LEG, degrees(2.49f, .19f, -4.25f));

    private static List<Box> gun(float pitch, boolean pistol, int mode, float phase, boolean aiming) {
        var head = new Box(Part.HEAD, new Vec3(0, 1.39265, .05786), NECK, HEAD, degrees(0, 0, .54f + pitch));
        var right = new Box(Part.ARM, new Vec3(-.16047, 1.17039, -.05567), RIGHT, ARM,
                degrees(-2.85f, -.08f, -90.29f + pitch));
        var left = pistol
                ? new Box(Part.ARM, new Vec3(.14876, 1.18512, .13008), LEFT, ARM,
                        degrees(9.06f, -47.3f, -97.95f + pitch))
                : new Box(Part.ARM, new Vec3(.14884, 1.22906, .36445), LEFT, ARM,
                        degrees(28.4f, -36.43f, -100.3f + pitch));
        Box torso = pistol ? PISTOL_TORSO : RIFLE_TORSO;
        Box r = RIFLE_RIGHT_LEG, l = RIFLE_LEFT_LEG;
        if (mode != 0) {
            boolean sprint = mode == 2;
            int[][] gait = sprint ? RUN : WALK;
            r = foot(gait, phase, false);
            l = foot(gait, phase, true);
            float a = phase * Mth.TWO_PI / gait.length;
            float c = Mth.cos(a), s = Mth.sin(a);
            if (!aiming) {
                if (sprint) {
                    torso = new Box(Part.TORSO, new Vec3(0, 1.41, .06), DOWN, CHEST, degrees(-2, -6.5f + 3*c, 9));
                    var arms = pistol ? PISTOL_SPRINT : SPRINT_ARMS;
                    right = sprintArm(arms, phase, pitch, false);
                    left = sprintArm(arms, phase, pitch, true);
                } else {
                    torso = new Box(Part.TORSO, new Vec3(0, 1.39, .06), DOWN, CHEST, degrees(-5, -37+5*c, 11));
                    right = new Box(Part.ARM, new Vec3(-.17+.01*s, 1.18, -.07+.01*s), RIGHT, ARM,
                            degrees(-2.5f, -2*s, pitch-84));
                    left = pistol
                            ? new Box(Part.ARM, new Vec3(.13+.015*c, 1.19, .05+.018*s), LEFT, ARM,
                                    degrees(0, -39, pitch-87))
                            : new Box(Part.ARM, new Vec3(.14+.02*c, 1.235, .282+.02*s), LEFT, ARM,
                                    degrees(28.4f, -36.43f, pitch-92.3f));
                }
            }
        }
        if (aiming) {
            head = new Box(Part.HEAD, new Vec3(0, 1.386, .08), NECK, HEAD, degrees(10, 0, pitch+.3f));
            if (pistol) {
                torso = new Box(Part.TORSO, new Vec3(0, 1.372, .085), DOWN, CHEST, degrees(0, -15, 10));
                right = new Box(Part.ARM, new Vec3(-.189, 1.233, .15), RIGHT, ARM, degrees(-3, 0, pitch-90));
                left = new Box(Part.ARM, new Vec3(.092, 1.238, .221), LEFT, ARM, degrees(-6, -38, pitch-82));
            } else {
                torso = new Box(Part.TORSO, new Vec3(0, 1.374, .08), DOWN, CHEST, degrees(-7, -44, 13));
                right = new Box(Part.ARM, new Vec3(-.16, 1.235, -.08), RIGHT, ARM, degrees(-3, 0, pitch-90));
                left = new Box(Part.ARM, new Vec3(.15, 1.196, .34), LEFT, ARM, degrees(28, -32.6f, pitch-110));
            }
        }
        return List.of(head, torso, right, left, r, l);
    }

    // Local contact measurements at one-tick intervals. Hip Y and Z in hundredths of a
    // block and leg pitch in degrees, first right then left. Interpolate through the wrap.
    private static final int[][] WALK = {
            {71,-8,41,75,18,-20}, {71,-8,45,70,17,-23}, {78,-4,35,70,8,-13}, {87,2,22,70,-4,0},
            {92,4,15,70,-9,6}, {85,10,-3,70,-9,12}, {79,14,-17,70,-9,27}, {75,14,-21,69,-9,37},
            {70,14,-25,69,-8,42}, {70,7,-17,74,-3,34}, {68,-7,0,84,9,17}, {68,-12,7,87,13,11},
            {68,-11,13,84,16,-3}, {70,-10,28,82,18,-16}
    };
    private static final int[][] RUN = {
            {78,-14,49,74,9,-25}, {77,-12,55,66,7,-22}, {80,-5,43,68,-5,-6}, {82,0,31,70,-14,6},
            {85,4,3,72,-13,13}, {88,9,-29,75,-12,31}, {77,9,-27,77,-12,46}, {65,10,-25,78,-11,52},
            {66,-4,-8,77,-5,40}, {68,-16,7,76,1,28}, {76,-16,16,82,6,0}, {80,-16,34,85,11,-28}
    };

    // At sprint speed the forearms swing across the chest. Sample shoulder contact every
    // second tick, independently of item geometry. Each side is XYZ (centiblocks) and ZYX (degrees).
    private static final int[][] SPRINT_ARMS = {
            {-32,117,21,-12,57,-102, 28,120,10,18,15,-95},
            {-33,116,17,-11,55,-98,  27,118,11,17,7,-88},
            {-35,115,9,-7,46,-81,    26,112,13,15,-5,-80},
            {-37,122,2,-7,46,-80,    28,117,6,12,-10,-80},
            {-37,113,3,-10,52,-91,   28,118,1,13,-4,-80},
            {-33,116,20,-13,58,-102, 28,120,9,17,13,-91}
    };

    private static final int[][] PISTOL_SPRINT = {
            {-19,120,11,12,16,-43, 18,118,12,-20,-14,-39},
            {-21,114,11,21,18,-39, 16,114,9,-12,-12,-34},
            {-22,120,11,18,17,-34, 15,120,9,-14,-13,-30},
            {-21,118,8,16,12,-44, 15,115,11,-16,-18,-39},
            {-20,115,5,10,9,-41, 16,108,9,-22,-21,-37},
            {-18,121,11,7,9,-35, 17,113,13,-25,-21,-31}
    };

    private static Box sprintArm(int[][] arms, float phase, float pitch, boolean left) {
        float sample = phase * .5f;
        int i = (int) sample, k = left ? 6 : 0;
        float f = sample - i;
        int[] a = arms[i], b = arms[(i + 1) % arms.length];
        var pivot = new Vec3(Mth.lerp(f, a[k], b[k]) * .01, Mth.lerp(f, a[k+1], b[k+1]) * .01,
                Mth.lerp(f, a[k+2], b[k+2]) * .01);
        return new Box(Part.ARM, pivot, left ? LEFT : RIGHT, ARM,
                degrees(Mth.lerp(f, a[k+3], b[k+3]), Mth.lerp(f, a[k+4], b[k+4]),
                        pitch + Mth.lerp(f, a[k+5], b[k+5])));
    }

    private static Box foot(int[][] gait, float phase, boolean left) {
        int i = (int) phase, k = left ? 3 : 0;
        float f = phase - i;
        int[] a = gait[i], b = gait[(i + 1) % gait.length];
        var pivot = new Vec3(left ? (gait == RUN ? .11 : .13) : -.12,
                Mth.lerp(f, a[k], b[k]) * .01, Mth.lerp(f, a[k+1], b[k+1]) * .01);
        return new Box(Part.LEG, pivot, DOWN, LEG,
                degrees(left ? 2 : 0, left ? 0 : -4, Mth.lerp(f, a[k+2], b[k+2])));
    }
}

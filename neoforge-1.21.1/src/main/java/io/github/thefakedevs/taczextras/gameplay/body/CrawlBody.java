package io.github.thefakedevs.taczextras.gameplay.body;

import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody.Box;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody.Part;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.List;

/** Positions of the six skin volumes during a crawl, relative to the vanilla player anchor. */
final class CrawlBody {
    private CrawlBody() {}

    private static final double PIXEL = .9375 / 16;
    private static final AABB HEAD = size(8, 8, 8), TORSO = size(8, 4, 12), LEG = size(4, 4, 12);
    private static final AABB FLAT_ARM = size(3, 4, 12), ARM = size(3, 12, 4);
    private static final Vec3 NECK = new Vec3(0, 4 * PIXEL, 0), BACK = new Vec3(0, 0, -6 * PIXEL);

    private static AABB size(int x, int y, int z) {
        return AABB.ofSize(Vec3.ZERO, x * PIXEL, y * PIXEL, z * PIXEL);
    }

    // On land the vanilla swimming pose still swings both arms with walkAnimation.position.
    // The upper arms turn out, pull towards the legs, then return to the front.
    static List<Box> free(List<Box> resting, float position, float turn) {
        float t = Mth.positiveModulo(position, 26f);
        // The land crawl rotates the skin by -90 degrees before the head's own yaw and pitch.
        // Only the head follows the look direction when there is no gun animation.
        Box head = resting.getFirst();
        if (Math.abs(turn) >= .001f) {
            var rotation = new Quaternionf().rotationX(-Mth.HALF_PI)
                    .rotateY(turn * Mth.DEG_TO_RAD).rotateX(-Mth.PI / 4);
            head = new Box(Part.HEAD, new Vec3(0, .3, .407), NECK.scale(-1), HEAD, rotation);
        }
        if (t < .001f) {
            if (head == resting.getFirst()) return resting;
            return List.of(head, resting.get(1), resting.get(2), resting.get(3), resting.get(4), resting.get(5));
        }
        float spread, pull;
        if (t < 14) {
            spread = (Mth.HALF_PI + .3f) * t * (65 - t) / (14 * 51);
            pull = 0;
        } else if (t < 22) {
            spread = (Mth.HALF_PI + .3f) * (22 - t) / 8;
            pull = Mth.HALF_PI * (t - 14) / 8;
        } else {
            spread = 0;
            pull = Mth.HALF_PI * (26 - t) / 4;
        }
        return List.of(head, resting.get(1), arm(-1, spread, pull), arm(1, spread, pull),
                resting.get(4), resting.get(5));
    }

    private static Box arm(int side, float spread, float pull) {
        Quaternionf rotation = new Quaternionf().rotationX(-Mth.HALF_PI)
                .rotateZYX(Mth.PI + side * spread, Mth.PI, pull);
        return new Box(Part.ARM, new Vec3(side * 5 * PIXEL, .3, .29),
                new Vec3(side * .5 * PIXEL, 4 * PIXEL, 0), ARM, rotation);
    }

    // Collision measurements at two-tick intervals. Each row gives the joint centre (XYZ
    // in hundredths of a block), then the yaw, pitch and roll of the limb in degrees.
    // The two hips have opposite phases. Keep the rifle hand independent of the pistol grip.
    private static final int[][] HIP = {
            {-26,16,-21,22,-11,-53}, {-28,13,-20,25,-8,-58}, {-24,13,-25,16,-8,-53},
            {-16,13,-33,0,-8,-44}, {-15,13,-31,-1,-10,-31}, {-15,14,-29,0,-11,-27},
            {-17,17,-27,4,-13,-31}, {-21,23,-23,13,-17,-41}
    };
    private static final int[][] PISTOL = {
            {-32,6,31,-18,0,-5}, {-33,8,27,-18,0,-5}, {-32,13,32,-18,0,-5},
            {-30,23,42,-18,0,-5}, {-28,10,55,-18,0,-5}, {-27,6,59,-18,0,-5},
            {-28,5,54,-18,0,-5}, {-30,4,42,-18,0,-5}
    };
    private static final int[][] RIFLE = {
            {-33,6,29,-20,-3,-54}, {-33,9,30,-20,0,-53}, {-30,20,45,-28,0,-53},
            {-29,24,52,-32,0,-53}, {-28,11,57,-46,0,-53}, {-28,6,57,-49,-2,-53},
            {-31,5,48,-36,-10,-57}, {-32,4,42,-30,-14,-60}
    };
    private static final int[][] SUPPORT = {
            {32,10,66,43,0,8}, {33,7,70,43,0,1}, {32,9,65,27,0,-1},
            {32,10,63,19,0,-1}, {26,8,45,-9,0,1}, {25,9,40,-14,0,4},
            {28,18,45,10,0,24}, {30,22,49,25,0,35}
    };

    static List<Box> gun(float t, float pitch, boolean pistol) {
        float lean = Mth.cos((t - 2) * Mth.TWO_PI / 16);
        float lift = Mth.cos((t - 6) * Mth.TWO_PI / 8) * .5f + .5f;
        Box head = new Box(Part.HEAD, new Vec3(.02 * lean, .20 + lift * .055, .407),
                NECK, HEAD, angles(-lean, 12.5f + lift * 8 + pitch, 5 * lean));
        Box chest = new Box(Part.TORSO, new Vec3(0, .18 + lift * .06, .407),
                BACK, TORSO, angles(-lean, -11 + lift * 2, -16 * lean));
        return List.of(head, chest,
                limb(pistol ? PISTOL : RIFLE, t, false, -1, pitch),
                limb(pistol ? PISTOL : SUPPORT, t, pistol, 1, pitch),
                limb(HIP, t, false, -1, 0), limb(HIP, t, true, 1, 0));
    }

    private static Quaternionf angles(float yaw, float pitch, float roll) {
        return new Quaternionf().rotationYXZ(-yaw * Mth.DEG_TO_RAD, pitch * Mth.DEG_TO_RAD, roll * Mth.DEG_TO_RAD);
    }

    private static Box limb(int[][] path, float t, boolean mirror, int side, float tilt) {
        float step = t * .5f + (mirror ? 4 : 0);
        int i = (int) step;
        float f = step - i;
        int[] a = path[i % path.length], b = path[(i + 1) % path.length];
        int sign = mirror ? -1 : 1;
        var joint = new Vec3(.01 * sign * Mth.lerp(f, a[0], b[0]), .01 * Mth.lerp(f, a[1], b[1]),
                .01 * Mth.lerp(f, a[2], b[2]));
        var orientation = angles(sign * Mth.lerp(f, a[3], b[3]), Mth.lerp(f, a[4], b[4]) + tilt,
                sign * Mth.lerp(f, a[5], b[5]));
        if (path == HIP) return new Box(Part.LEG, joint, BACK, LEG, orientation);
        return new Box(Part.ARM, joint, new Vec3(side * .5 * PIXEL, 0, 4 * PIXEL), FLAT_ARM, orientation);
    }
}

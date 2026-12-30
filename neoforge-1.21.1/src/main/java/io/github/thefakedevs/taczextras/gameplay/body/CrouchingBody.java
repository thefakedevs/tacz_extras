package io.github.thefakedevs.taczextras.gameplay.body;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.authlib.properties.Property;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody.Box;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody.Part;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody.Stance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static io.github.thefakedevs.taczextras.gameplay.body.StandingBody.*;

/** Bullet intersections in foot-relative space. The player entity and the camera stay untouched. */
final class CrouchingBody {
    private CrouchingBody() {}

    // The true model width is three or four pixels. Choose it from the existing
    // profile, never from a hit packet. DefaultPlayerSkin in 1.21.1 lists nine
    // slim and then nine wide variants. No client class or skin download here.
    enum Arms {
        SLIM(RIGHT, LEFT, ARM),
        WIDE(new Vec3(-PIXEL, -4 * PIXEL, 0), new Vec3(PIXEL, -4 * PIXEL, 0), size(4, 12, 4));

        final Vec3 right, left;
        final AABB bounds;
        Arms(Vec3 right, Vec3 left, AABB bounds) {
            this.right = right;
            this.left = left;
            this.bounds = bounds;
        }

        static Arms of(UUID id, Property textures) {
            Arms fallback = Math.floorMod(id.hashCode(), 18) < 9 ? SLIM : WIDE;
            if (textures == null || textures.value() == null || textures.value().length() > 16384) return fallback;
            try {
                String json = new String(Base64.getDecoder().decode(textures.value()), StandardCharsets.UTF_8);
                var root = JsonParser.parseString(json);
                if (!root.isJsonObject()) return fallback;
                var all = root.getAsJsonObject().get("textures");
                if (all == null || !all.isJsonObject()) return fallback;
                var skin = all.getAsJsonObject().get("SKIN");
                if (skin == null || !skin.isJsonObject()) return fallback;
                var meta = skin.getAsJsonObject().get("metadata");
                if (meta == null || !meta.isJsonObject()) return WIDE;
                var model = meta.getAsJsonObject().get("model");
                return model != null && model.isJsonPrimitive() && "slim".equals(model.getAsString()) ? SLIM : WIDE;
            } catch (IllegalArgumentException | JsonParseException ignored) {
                return fallback;
            }
        }
    }

    // Vanilla HumanoidModel crouch pivots in model pixels. PlayerRenderer also moves
    // the whole mesh down two unscaled pixels relative to the entity's feet.
    private static Vec3 pivot(double x, double y, double z) {
        return new Vec3(x * PIXEL, (24.0 - y) * PIXEL + .0009375 - .125, -z * PIXEL);
    }
    private static final Vec3 HEAD_BASE = pivot(0, 4.2, 0);
    private static final Vec3 RIGHT_SHOULDER = pivot(-5, 5.2, 0);
    private static final Vec3 LEFT_SHOULDER = pivot(5, 5.2, 0);
    private static final Vec3 RIGHT_HIP = pivot(-1.9, 12.2, 4);
    private static final Vec3 LEFT_HIP = pivot(1.9, 12.2, 4);
    private static final Box TORSO = new Box(Part.TORSO, pivot(0, 3.2, 0), DOWN, CHEST,
            new Quaternionf().rotationX(.5f));

    static List<Box> build(StandingBody.Frame f, Stance stance) {
        if (stance == Stance.RIFLE || stance == Stance.PISTOL) return gun(f, stance == Stance.PISTOL);
        float look = -f.turn() * Mth.DEG_TO_RAD, tilt = f.pitch() * Mth.DEG_TO_RAD;
        float bob = Mth.cos(f.age() * .09f) * .05f + .05f;
        float swing = Mth.sin(f.age() * .067f) * .05f;
        boolean sbw = stance == Stance.SBW;
        float r = sbw ? tilt - Mth.HALF_PI : f.holdsRight() ? -.5f*f.step() - Mth.PI/10 : -f.step();
        float l = sbw ? tilt - Mth.HALF_PI : f.holdsLeft() ? .5f*f.step() - Mth.PI/10 : f.step();
        return List.of(
            new Box(Part.HEAD, HEAD_BASE, NECK, HEAD, new Quaternionf().rotationYXZ(look, tilt, 0)),
            TORSO,
            new Box(Part.ARM, RIGHT_SHOULDER, f.arms().right, f.arms().bounds,
                    new Quaternionf().rotationZYX(-bob, sbw ? look + .1f : 0, r + .4f + swing)),
            new Box(Part.ARM, LEFT_SHOULDER, f.arms().left, f.arms().bounds,
                    new Quaternionf().rotationZYX(bob, sbw ? look - .5f : 0, l + .4f - swing)),
            new Box(Part.LEG, RIGHT_HIP, DOWN, LEG, new Quaternionf().rotationZYX(-.005f, -.005f, 1.4f*f.step())),
            new Box(Part.LEG, LEFT_HIP, DOWN, LEG, new Quaternionf().rotationZYX(.005f, .005f, -1.4f*f.step())));
    }

    // TaCZ has a separate crouching lower body. The rifle and pistol have different
    // upper poses, and aiming keeps those poses while the feet continue their cycle.
    private static final Box BACK_LEG = new Box(Part.LEG, new Vec3(-.11865, .45699, .00586),
            DOWN, LEG, degrees(-2.15f,-4.13f,34.29f));
    private static final Box FRONT_LEG = new Box(Part.LEG, new Vec3(.13037, .57125, .21533),
            DOWN, LEG, degrees(2.49f,.22f,-.745f));
    private static final Box RIFLE = new Box(Part.TORSO, new Vec3(0,1.128,.05859),
            DOWN, CHEST, degrees(-4.94f,-44.51f,10.55f));
    private static final Box PISTOL = new Box(Part.TORSO, new Vec3(0,1.128,.05859),
            DOWN, CHEST, degrees(-1.39f,-27.25f,8.44f));
    private static final Box RIFLE_AIM = new Box(Part.TORSO, new Vec3(0,1.123,.0846),
            DOWN, CHEST, degrees(-6.89f,-44.31f,13.33f));
    private static final Box PISTOL_AIM = new Box(Part.TORSO, new Vec3(0,1.123,.0846),
            DOWN, CHEST, degrees(-.03f,-14.88f,9.83f));

    private static List<Box> gun(StandingBody.Frame f, boolean pistol) {
        float pitch = f.pitch(), phase = f.phase();
        boolean moving = f.mode() == CROUCH_WALK;
        Box head, torso, right, left;
        if (f.aiming()) {
            head = new Box(Part.HEAD, new Vec3(0,1.135,.076), NECK, HEAD, degrees(10,0,pitch+.4f));
            torso = pistol ? PISTOL_AIM : RIFLE_AIM;
            right = new Box(Part.ARM, pistol ? new Vec3(-.189,.985,.149) : new Vec3(-.16,.985,-.085),
                    f.arms().right, f.arms().bounds, degrees(-2.86f,.05f,pitch-90.27f));
            left = pistol
                    ? new Box(Part.ARM, new Vec3(.093,.997,.221), f.arms().left, f.arms().bounds, degrees(-5.85f,-37.74f,pitch-82.03f))
                    : new Box(Part.ARM, new Vec3(.151,.947,.338), f.arms().left, f.arms().bounds, degrees(28.01f,-32.59f,pitch-110.19f));
        } else if (moving && !pistol) {
            // Two vertical bobs and one lateral sway per full stride.
            float stride = phase * Mth.TWO_PI / STEP.length;
            float bob = Mth.cos(2 * stride), lift = Mth.sin(2 * stride), sway = Mth.sin(stride);
            head = new Box(Part.HEAD, new Vec3(0,1.161-.02432*bob,.14429-.00806*bob), NECK, HEAD,
                    degrees(0,0,pitch));
            torso = new Box(Part.TORSO, new Vec3(0,1.1601-.0146*bob,.1187-.0161*bob), DOWN, CHEST,
                    degrees(-6.396f+1.458f*bob,-44.344f-.167f*bob,15.4f-1.125f*bob));
            right = new Box(Part.ARM, new Vec3(-.16,1.0286-.003*bob-.0063*lift,-.0035+.0026*bob),
                    f.arms().right, f.arms().bounds, degrees(-2.5f,-.21f-1.81f*sway,pitch-90.81f+.41f*bob));
            left = new Box(Part.ARM, new Vec3(.1424-.0026*sway,1.034-.0054*bob-.0081*lift,.418+.0036*bob),
                    f.arms().left, f.arms().bounds, degrees(28.4f,-36.43f,pitch-116.3f));
        } else {
            head = new Box(Part.HEAD, new Vec3(0,1.144,.058), NECK, HEAD, degrees(0,0,pitch+.54f));
            torso = pistol ? PISTOL : RIFLE;
            right = new Box(Part.ARM, new Vec3(-.16,.92,-.059), f.arms().right, f.arms().bounds, degrees(-2.87f,.02f,pitch-90.14f));
            left = pistol
                    ? new Box(Part.ARM, new Vec3(.15,.93,.13), f.arms().left, f.arms().bounds, degrees(9.06f,-47.3f,pitch-97.95f))
                    : new Box(Part.ARM, new Vec3(.151,.974,.364), f.arms().left, f.arms().bounds, degrees(28.4f,-36.43f,pitch-100.3f));
        }
        return List.of(head,torso,right,left,moving ? foot(phase,false,pistol) : BACK_LEG,
                moving ? foot(phase,true,pistol) : FRONT_LEG);
    }

    // One 20-tick cycle sampled from the in-game crouch animation. Each leg stores
    // hip Y/Z in milliblocks followed by Z/Y/X rotations in tenths of a degree.
    private static final int[][] STEP = {
        {458,-74,-21,-41,342, 571,240,25,2,-5},
        {475,-64,-21,-41,335, 569,219,25,2,2},
        {515,-41,-19,-41,317, 564,185,25,1,27},
        {566,-12,-17,-41,294, 562,168,24,-1,65},
        {607,11,-16,-41,275, 556,154,24,-3,114},
        {622,20,-15,-41,267, 550,144,23,-5,167},
        {618,17,-12,-41,229, 539,130,23,-7,221},
        {604,9,-5,-42,143, 522,106,22,-9,270},
        {588,-1,3,-43,36, 513,94,22,-11,308},
        {574,-10,10,-44,-51, 501,61,22,-12,332},
        {569,-13,12,-45,-86, 491,34,22,-12,342},
        {568,-17,12,-45,-76, 502,55,22,-12,334},
        {566,-25,9,-45,-46, 527,104,22,-11,317},
        {564,-35,5,-44,2, 559,166,22,-10,295},
        {563,-43,1,-44,61, 584,216,22,-10,277},
        {562,-46,-5,-43,127, 595,236,22,-9,269},
        {550,-49,-10,-43,193, 593,238,22,-8,238},
        {525,-56,-14,-42,253, 587,239,23,-5,172},
        {494,-65,-18,-42,300, 580,239,24,-2,89},
        {468,-72,-21,-41,331, 574,240,25,1,22}
    };

    private static Box foot(float phase, boolean left, boolean pistol) {
        int i = (int)phase % STEP.length, k = left ? 5 : 0;
        int[] a = STEP[i], b = STEP[(i+1) % STEP.length];
        float f = phase-(int)phase;
        double dz = pistol ? (left ? -.05273 : .05859) : 0;
        Vec3 hip = new Vec3(left ? .1305 : -.1185, .001*Mth.lerp(f,a[k],b[k]),
                .001*Mth.lerp(f,a[k+1],b[k+1]) + dz);
        return new Box(Part.LEG, hip, DOWN, LEG, degrees(.1f*Mth.lerp(f,a[k+2],b[k+2]),
                .1f*Mth.lerp(f,a[k+3],b[k+3]), .1f*Mth.lerp(f,a[k+4],b[k+4])));
    }
}

package io.github.thefakedevs.taczextras.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.config.client.RenderConfig;
import io.github.thefakedevs.taczextras.TaczExtras;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.gameplay.TracerGeometry;
import io.github.thefakedevs.taczextras.network.TracerSegments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;

@EventBusSubscriber(modid = TaczExtras.MOD_ID, value = Dist.CLIENT)
public final class ShooterTracers {
    private static final int MAX_FLIGHTS = 384;
    private static final int MAX_STEPS_PER_FLIGHT = 8;
    private static final int MAX_PLAYBACK_DELAY_TICKS = 2;
    private static final double VISIBLE_TICKS = 3.5;
    private static final double FADE_TICKS = 1.5;
    private static final LinkedHashMap<Integer, Flight> FLIGHTS = new LinkedHashMap<>(16, 0.75f, true);
    private static ClientLevel level;
    private static long tick;

    private ShooterTracers() {}

    private record TimedSegment(TracerSegments.Segment segment, long begin) {
        boolean follows(TimedSegment previous) {
            return segment.step() == previous.segment.step() + 1
                    && segment.start().distanceToSqr(previous.segment.end()) <= 1.0e-6;
        }
    }

    // widening interpolates the old and enhanced widths after their respective distance limits.
    // The core and the glint follow the same profile so a thin rifle trace stays small in a scope.
    record Appearance(double length, double widthMultiplier, float opacity, double widening) {
        private static final Appearance STANDARD = new Appearance(16, 0.56, 0.9f, 0.5);
        private static final Appearance PELLET = new Appearance(7, 0.49, 0.33f, 1);
        private static final Appearance HEAVY_RIFLE = new Appearance(19, 0.64, 1.1f, 0);
        private static final Appearance LIGHT = new Appearance(12, 0.52, 0.63f, 0.5);

        double halfWidth(double distance) {
            double classic = Math.clamp(distance * 0.0015, 0.035, 0.48);
            double enhanced = Math.max(0.035, distance * 0.004);
            return (classic + widening * (enhanced - classic)) * widthMultiplier;
        }

        double coreScale() { return 0.35 + widening * 0.20; }
        double tipScale() { return 0.60 + widening * 0.15; }

        static Appearance forStyle(TracerSegments.Style style) {
            return switch (style) {
                case STANDARD -> STANDARD;
                case PELLET -> PELLET;
                case HEAVY_RIFLE -> HEAVY_RIFLE;
                case LIGHT -> LIGHT;
            };
        }
    }

    private static final class Flight {
        private final ArrayDeque<TimedSegment> path = new ArrayDeque<>();
        private final boolean ownShot;

        Flight(boolean ownShot) {
            this.ownShot = ownShot;
        }

        void add(TracerSegments.Segment segment) {
            TimedSegment previous = path.peekLast();
            if (previous != null && previous.segment.step() >= segment.step()) return;
            long begin = previous == null ? tick + 1 : Math.max(tick + 1, previous.begin + 1);
            if (begin > tick + MAX_PLAYBACK_DELAY_TICKS) {
                // Skip segments that arrived late and have not started playing. A gap draws no connector.
                while (!path.isEmpty() && path.getLast().begin > tick) path.removeLast();
                begin = tick + 1;
            }
            path.addLast(new TimedSegment(segment, begin));
            while (path.size() > MAX_STEPS_PER_FLIGHT) path.removeFirst();
        }
    }

    // NeoForge's payload registrar dispatches handlers on the game thread by default.
    public static void receive(TracerSegments payload) {
        ClientLevel current = Minecraft.getInstance().level;
        useLevel(current);
        if (current == null || !current.dimension().location().equals(payload.dimension())) return;
        for (var segment : payload.segments()) {
            if (!enabled(segment.ownShot())) continue;
            Flight flight = FLIGHTS.get(segment.entityId());
            if (flight == null || flight.ownShot != segment.ownShot()) {
                if (flight == null && FLIGHTS.size() >= MAX_FLIGHTS) FLIGHTS.pollFirstEntry();
                flight = new Flight(segment.ownShot());
                FLIGHTS.put(segment.entityId(), flight);
            }
            flight.add(segment);
        }
    }

    public static boolean replaces(ClientLevel current, int entityId, float partialTick) {
        if (level != current) return false;
        Flight flight = FLIGHTS.get(entityId);
        Minecraft mc = Minecraft.getInstance();
        return flight != null && visible(flight, mc) && drawFlight(null, null, current,
                mc.gameRenderer.getMainCamera().getPosition(), null, tick + partialTick, flight);
    }

    private static boolean enabled(boolean ownShot) {
        return ownShot ? TaczExtrasConfig.CLIENT.showShooterTracers.get()
                : TaczExtrasConfig.CLIENT.showObserverTracers.get();
    }

    private static boolean visible(Flight flight, Minecraft mc) {
        return enabled(flight.ownShot) && (!flight.ownShot || !mc.options.getCameraType().isFirstPerson()
                || RenderConfig.FIRST_PERSON_BULLET_TRACER_ENABLE.get());
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        useLevel(Minecraft.getInstance().level);
        tick++;
        FLIGHTS.values().removeIf(flight -> tick - flight.path.getLast().begin >= VISIBLE_TICKS);
    }

    private static void useLevel(ClientLevel current) {
        if (level != current) {
            FLIGHTS.clear();
            level = current;
            tick = 0;
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        // Draw into the world framebuffer after shader packs have composited their own buffers.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || FLIGHTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (level == null || level != mc.level) return;

        Vec3 camera = event.getCamera().getPosition();
        Vec3 viewUp = new Vec3(event.getCamera().getUpVector());
        Matrix4f pose = event.getModelViewMatrix();
        double now = tick + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffer = mc.renderBuffers().bufferSource();
        var type = RenderType.debugStructureQuads(); // Color only, with depth testing against the world.
        var vertices = buffer.getBuffer(type);
        for (Flight flight : FLIGHTS.values()) {
            if (visible(flight, mc)) drawFlight(vertices, pose, level, camera, viewUp, now, flight);
        }
        buffer.endBatch(type);
    }

    // The native renderer checks the same visible geometry before giving up its fallback.
    private static boolean drawFlight(VertexConsumer vertices, Matrix4f pose, ClientLevel world, Vec3 camera,
                                      Vec3 viewUp, double now, Flight flight) {
        var appearance = Appearance.forStyle(flight.path.getLast().segment.style());
        double remaining = appearance.length;
        TimedSegment following = null;
        float alpha = 1;
        boolean rendered = false;
        for (var it = flight.path.descendingIterator(); it.hasNext() && remaining > 0; ) {
            TimedSegment timed = it.next();
            if (now < timed.begin) continue;
            var segment = timed.segment;
            if (following == null) {
                alpha = (float) Mth.clamp((VISIBLE_TICKS - (now - timed.begin)) / FADE_TICKS, 0.0, 1.0);
                if (alpha <= 0) return false;
            } else if (!following.follows(timed)) {
                break;
            }

            double fraction = Mth.clamp(now - timed.begin, 0.0, 1.0);
            Vec3 head = segment.start().lerp(segment.end(), fraction);
            double length = Math.min(remaining, head.distanceTo(segment.start()) - segment.muzzleTrim());
            if (length > 1.0e-5) {
                Vec3 tail = head.subtract(head.subtract(segment.start()).normalize().scale(length));
                var span = TracerGeometry.clipToRange(tail, head, camera, TracerSegments.MAX_RANGE);
                if (span != null) {
                    for (var piece : TracerGeometry.loadedSpans(span, world::hasChunkAt)) {
                        if (vertices == null) return true;
                        drawSegment(vertices, pose, camera, viewUp, piece.start(), piece.end(),
                                alpha, appearance, following == null && piece.end().equals(head));
                        rendered = true;
                    }
                }
                remaining -= length;
            }
            if (segment.muzzleTrim() > 0) break;
            following = timed;
        }
        return rendered;
    }

    private static void drawSegment(VertexConsumer vertices, Matrix4f pose, Vec3 camera, Vec3 viewUp,
                                    Vec3 tail, Vec3 head, float fade, Appearance appearance, boolean showTip) {
        Vec3 middle = tail.lerp(head, 0.5);
        double distance = camera.distanceTo(middle);
        Vec3 beam = head.subtract(tail).normalize();
        Vec3 side = beam.cross(camera.subtract(middle));
        if (side.lengthSqr() < 1.0e-8) side = beam.cross(viewUp);
        side = side.normalize().scale(appearance.halfWidth(distance));
        float alpha = fade * appearance.opacity;
        Vec3 start = tail.subtract(camera);
        Vec3 end = head.subtract(camera);
        quad(vertices, pose, start, end, side, 255, 127, 34, (int) (120 * alpha));
        quad(vertices, pose, start, end, side.scale(appearance.coreScale()), 255, 237, 167, (int) (230 * alpha));
        if (!showTip) return;
        // Keep the head-on glint smaller than the ribbon so it reads as a point in a scope.
        Vec3 tip = side.scale(appearance.tipScale());
        Vec3 across = beam.cross(tip);
        vertex(vertices, pose, end.add(tip), 255, 183, 87, (int) (210 * alpha));
        vertex(vertices, pose, end.add(across), 255, 237, 167, (int) (230 * alpha));
        vertex(vertices, pose, end.subtract(tip), 255, 183, 87, (int) (210 * alpha));
        vertex(vertices, pose, end.subtract(across), 255, 237, 167, (int) (230 * alpha));
    }

    private static void quad(VertexConsumer vertices, Matrix4f pose, Vec3 start, Vec3 end, Vec3 side,
                             int red, int green, int blue, int alpha) {
        vertex(vertices, pose, start.add(side), red, green, blue, alpha);
        vertex(vertices, pose, end.add(side), red, green, blue, alpha);
        vertex(vertices, pose, end.subtract(side), red, green, blue, alpha);
        vertex(vertices, pose, start.subtract(side), red, green, blue, alpha);
    }

    private static void vertex(VertexConsumer vertices, Matrix4f pose, Vec3 point,
                               int red, int green, int blue, int alpha) {
        vertices.addVertex(pose, (float) point.x, (float) point.y, (float) point.z).setColor(red, green, blue, alpha);
    }
}

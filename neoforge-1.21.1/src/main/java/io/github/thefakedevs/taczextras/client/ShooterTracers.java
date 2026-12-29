package io.github.thefakedevs.taczextras.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.config.client.RenderConfig;
import io.github.thefakedevs.taczextras.TaczExtras;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.network.TracerSegments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

@EventBusSubscriber(modid = TaczExtras.MOD_ID, value = Dist.CLIENT)
public final class ShooterTracers {
    private static final int MAX_FLIGHTS = 256;
    private static final int MAX_STEPS_PER_FLIGHT = 8;
    private static final int MAX_PLAYBACK_DELAY_TICKS = 2;
    private static final int NATIVE_REPLACEMENT_TICKS = 12;
    private static final Map<Integer, Flight> FLIGHTS = new HashMap<>();
    private static ClientLevel level;
    private static long tick;

    private ShooterTracers() {}

    private record TimedSegment(TracerSegments.Segment segment, long begin) {
        boolean follows(TimedSegment previous) {
            return begin == previous.begin + 1 && segment.step() == previous.segment.step() + 1
                    && segment.start().distanceToSqr(previous.segment.end()) <= 1.0e-6;
        }
    }

    private record Appearance(double length, double width, float opacity) {
        private static final Appearance STANDARD = new Appearance(16, 0.56, 0.9f);
        private static final Appearance PELLET = new Appearance(7, 0.49, 0.20f);
        private static final Appearance HEAVY_RIFLE = new Appearance(19, 0.64, 1.1f);
        private static final Appearance LIGHT = new Appearance(12, 0.52, 0.63f);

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
        private long received;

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
            received = tick;
        }
    }

    // NeoForge's payload registrar dispatches handlers on the game thread by default.
    public static void receive(TracerSegments payload) {
        ClientLevel current = Minecraft.getInstance().level;
        useLevel(current);
        if (current == null || !current.dimension().location().equals(payload.dimension())
                || !TaczExtrasConfig.CLIENT.showShooterTracers.get()) return;
        for (var segment : payload.segments()) {
            Flight flight = FLIGHTS.get(segment.entityId());
            if (flight == null) {
                if (FLIGHTS.size() >= MAX_FLIGHTS) continue;
                flight = new Flight();
                FLIGHTS.put(segment.entityId(), flight);
            }
            flight.add(segment);
        }
    }

    public static boolean replaces(ClientLevel current, int entityId) {
        return level == current && TaczExtrasConfig.CLIENT.showShooterTracers.get()
                && FLIGHTS.containsKey(entityId);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        useLevel(Minecraft.getInstance().level);
        tick++;
        FLIGHTS.values().removeIf(flight -> tick - flight.received > NATIVE_REPLACEMENT_TICKS);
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
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || FLIGHTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (level == null || level != mc.level || !TaczExtrasConfig.CLIENT.showShooterTracers.get()
                || (mc.options.getCameraType().isFirstPerson() && !RenderConfig.FIRST_PERSON_BULLET_TRACER_ENABLE.get())) {
            return;
        }

        Vec3 camera = event.getCamera().getPosition();
        Vec3 viewUp = new Vec3(event.getCamera().getUpVector());
        Matrix4f pose = event.getPoseStack().last().pose();
        double now = tick + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var buffer = mc.renderBuffers().bufferSource();
        var type = RenderType.debugStructureQuads(); // Color only, with depth testing against the world.
        var vertices = buffer.getBuffer(type);
        for (Flight flight : FLIGHTS.values()) drawFlight(vertices, pose, level, camera, viewUp, now, flight);
        buffer.endBatch(type);
    }

    private static void drawFlight(VertexConsumer vertices, Matrix4f pose, ClientLevel world, Vec3 camera,
                                   Vec3 viewUp, double now, Flight flight) {
        var appearance = Appearance.forStyle(flight.path.getLast().segment.style());
        double remaining = appearance.length;
        TimedSegment following = null;
        float alpha = 1;
        for (var it = flight.path.descendingIterator(); it.hasNext() && remaining > 0; ) {
            TimedSegment timed = it.next();
            if (now < timed.begin) continue;
            var segment = timed.segment;
            if (following == null) {
                alpha = (float) Mth.clamp(2.0 - (now - timed.begin), 0.0, 1.0);
                if (alpha <= 0) return;
            } else if (!following.follows(timed)) {
                break;
            }

            double fraction = Mth.clamp(now - timed.begin, 0.0, 1.0);
            Vec3 head = segment.start().lerp(segment.end(), fraction);
            double length = Math.min(remaining, head.distanceTo(segment.start()) - segment.muzzleTrim());
            if (length > 1.0e-5) {
                Vec3 tail = head.subtract(head.subtract(segment.start()).normalize().scale(length));
                drawSegment(vertices, pose, world, camera, viewUp, tail, head, alpha * appearance.opacity,
                        appearance.width);
                remaining -= length;
            }
            if (segment.muzzleTrim() > 0) break;
            following = timed;
        }
    }

    private static void drawSegment(VertexConsumer vertices, Matrix4f pose, ClientLevel world, Vec3 camera,
                                    Vec3 viewUp, Vec3 tail, Vec3 head, float alpha, double widthMultiplier) {
        Vec3 middle = tail.lerp(head, 0.5);
        double distance = camera.distanceTo(middle);
        if (distance > TracerSegments.MAX_RANGE || !world.hasChunkAt(BlockPos.containing(middle))) return;

        Vec3 beam = head.subtract(tail).normalize();
        Vec3 side = beam.cross(camera.subtract(middle));
        if (side.lengthSqr() < 1.0e-8) side = beam.cross(viewUp);
        double width = Mth.clamp(distance * 0.0015, 0.035, 0.48) * widthMultiplier;
        side = side.normalize().scale(width);
        Vec3 start = tail.subtract(camera);
        Vec3 end = head.subtract(camera);
        quad(vertices, pose, start, end, side, 255, 127, 34, (int) (120 * alpha));
        quad(vertices, pose, start, end, side.scale(0.35), 255, 237, 167, (int) (230 * alpha));
        // Keep the head-on glint smaller than the ribbon so it reads as a point in a scope.
        Vec3 tip = side.scale(0.60);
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

package io.github.thefakedevs.taczextras.network;

import io.github.thefakedevs.taczextras.TaczExtras;
import io.github.thefakedevs.taczextras.client.ShooterTracers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;

public record TracerSegments(ResourceLocation dimension, List<Segment> segments) implements CustomPacketPayload {
    public static final int MAX_SEGMENTS = 64;
    public static final double MAX_RANGE = 384;
    public static final double MUZZLE_CLEARANCE = 8;
    private static final int TRIM_PRESENT = 4;
    private static final int OTHER_SHOOTER = 8;
    private static final int TRIM_UNITS_PER_BLOCK = 16;
    public static final Type<TracerSegments> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(TaczExtras.MOD_ID, "tracer_segments_v2"));

    public enum Style {
        STANDARD, PELLET, HEAVY_RIFLE, LIGHT;

        private static final Style[] BY_ID = values();
    }

    public record Segment(int entityId, int step, Vec3 start, Vec3 end, Style style, double muzzleTrim,
                          boolean ownShot) {}

    private static final StreamCodec<RegistryFriendlyByteBuf, TracerSegments> CODEC = codec(false);

    public record Nearby(TracerSegments traces) implements CustomPacketPayload {
        public static final Type<Nearby> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(TaczExtras.MOD_ID, "tracer_segments_v3"));
        private static final StreamCodec<RegistryFriendlyByteBuf, TracerSegments> DATA = codec(true);
        private static final StreamCodec<RegistryFriendlyByteBuf, Nearby> CODEC = StreamCodec.of(
                (buf, packet) -> DATA.encode(buf, packet.traces), buf -> new Nearby(DATA.decode(buf)));

        @Override public Type<Nearby> type() { return TYPE; }
    }

    private static StreamCodec<RegistryFriendlyByteBuf, TracerSegments> codec(boolean carriesOwnership) {
        return StreamCodec.of(
            (buf, payload) -> {
                buf.writeResourceLocation(payload.dimension);
                buf.writeVarInt(payload.segments.size());
                for (Segment segment : payload.segments) {
                    buf.writeVarInt(segment.entityId);
                    buf.writeVarInt(segment.step);
                    int flags = segment.style.ordinal();
                    if (segment.muzzleTrim > 0) flags |= TRIM_PRESENT;
                    if (carriesOwnership && !segment.ownShot) flags |= OTHER_SHOOTER;
                    buf.writeByte(flags);
                    if ((flags & TRIM_PRESENT) != 0) {
                        buf.writeByte((int) Math.ceil(segment.muzzleTrim * TRIM_UNITS_PER_BLOCK));
                    }
                    writePoint(buf, segment.start);
                    // Send the local displacement in floats. The world position keeps double precision.
                    Vec3 delta = segment.end.subtract(segment.start);
                    buf.writeFloat((float) delta.x);
                    buf.writeFloat((float) delta.y);
                    buf.writeFloat((float) delta.z);
                }
            }, buf -> {
                ResourceLocation dimension = buf.readResourceLocation();
                int count = buf.readVarInt();
                if (count < 1 || count > MAX_SEGMENTS) throw new IllegalArgumentException("Invalid tracer count");
                List<Segment> segments = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    int entityId = buf.readVarInt();
                    int step = buf.readVarInt();
                    int flags = buf.readUnsignedByte();
                    int style = flags & (TRIM_PRESENT - 1);
                    int allowedFlags = carriesOwnership ? 15 : 7;
                    if (style >= Style.BY_ID.length || (flags & ~allowedFlags) != 0) {
                        throw new IllegalArgumentException("Invalid tracer style");
                    }
                    double trim = (flags & TRIM_PRESENT) == 0 ? 0
                            : Math.min(MUZZLE_CLEARANCE, buf.readUnsignedByte() / (double) TRIM_UNITS_PER_BLOCK);
                    Vec3 start = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
                    Vec3 end = start.add(buf.readFloat(), buf.readFloat(), buf.readFloat());
                    segments.add(new Segment(entityId, step, start, end, Style.BY_ID[style], trim,
                            (flags & OTHER_SHOOTER) == 0));
                }
                return new TracerSegments(dimension, segments);
            });
    }

    public TracerSegments {
        segments = List.copyOf(segments);
    }

    private static void writePoint(RegistryFriendlyByteBuf buf, Vec3 point) {
        buf.writeDouble(point.x);
        buf.writeDouble(point.y);
        buf.writeDouble(point.z);
    }

    @Override public Type<TracerSegments> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional()
                .playToClient(TYPE, CODEC, (payload, context) -> ShooterTracers.receive(payload))
                .playToClient(Nearby.TYPE, Nearby.CODEC, (payload, context) -> ShooterTracers.receive(payload.traces));
    }
}

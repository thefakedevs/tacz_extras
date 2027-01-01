package io.github.thefakedevs.taczextras.network;

import io.github.thefakedevs.taczextras.TaczExtras;
import io.github.thefakedevs.taczextras.client.UnderbarrelView;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Sent only to the operator, once per accepted action or interrupted reload. */
public record UnderbarrelMotion(Action action, int slot) implements CustomPacketPayload {
    public enum Action { LOAD, CANCEL, FIRE }

    public static final Type<UnderbarrelMotion> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TaczExtras.MOD_ID, "underbarrel_motion"));
    private static final StreamCodec<RegistryFriendlyByteBuf, UnderbarrelMotion> CODEC = StreamCodec.of(
            (buffer, motion) -> {
                buffer.writeEnum(motion.action);
                buffer.writeByte(motion.slot);
            },
            buffer -> new UnderbarrelMotion(buffer.readEnum(Action.class), buffer.readUnsignedByte()));

    @Override public Type<UnderbarrelMotion> type() { return TYPE; }

    public static void send(ServerPlayer player, Action action, int slot) {
        if (!player.hasDisconnected() && player.connection.hasChannel(TYPE)) {
            PacketDistributor.sendToPlayer(player, new UnderbarrelMotion(action, slot));
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TYPE, CODEC, (motion, context) -> UnderbarrelView.receive(motion));
    }
}

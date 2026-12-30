package io.github.thefakedevs.taczextras.network;

import io.github.thefakedevs.taczextras.TaczExtras;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public record UnderbarrelAction(boolean reload, int slot) implements CustomPacketPayload {
    public static final Type<UnderbarrelAction> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(TaczExtras.MOD_ID, "underbarrel_action"));
    private static final StreamCodec<RegistryFriendlyByteBuf, UnderbarrelAction> CODEC = StreamCodec.of(
            (buffer, action) -> {
                buffer.writeBoolean(action.reload());
                buffer.writeByte(action.slot());
            },
            buffer -> new UnderbarrelAction(buffer.readBoolean(), buffer.readUnsignedByte()));

    @Override
    public Type<UnderbarrelAction> type() {
        return TYPE;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(TYPE, CODEC, (action, context) -> {
            if (context.player() instanceof ServerPlayer player && action.slot() == player.getInventory().selected) {
                Underbarrel.handle(player, action.reload());
            }
        });
    }
}

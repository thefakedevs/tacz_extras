package dev.svocraft.test;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.HitboxHelper;
import com.mojang.authlib.GameProfile;
import io.github.thefakedevs.taczextras.gameplay.body.BodyTrace;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.UUID;

/** Real seats plus the two mods' historical boxes. Runs only in the disposable test world. */
final class SeatHistoryTest {
    private static void remember(ServerPlayer player, int samples) {
        for (int i = 0; i < samples; i++) {
            com.tacz.guns.util.HitboxHelper.onPlayerTick(player);
            HitboxHelper.INSTANCE.onPlayerTick(player);
        }
    }

    private static void checkHistory(ServerPlayer player, boolean onFoot, String phase) {
        // Both mods use three ticks at 150 ms. Preserve the snapshot across their transforms.
        for (AABB box : List.of(com.tacz.guns.util.HitboxHelper.getBoundingBox(player, 3),
                HitboxHelper.getBoundingBox(player, 3))) {
            var transformed = box.expandTowards(0, .0625, 0).move(.12, 0, -.2);
            if ((BodyTrace.forShot(player, transformed) != null) != onFoot)
                throw new AssertionError("Unexpected player hit zones during " + phase);
        }
    }

    static void run(ServerLevel world) {
        var server = world.getServer();
        var profile = new GameProfile(UUID.randomUUID(), "SeatProbe");
        // NeoForge's FakePlayer always refuses to mount, so use a local server player without a socket.
        var player = new ServerPlayer(server, world, profile, ClientInformation.createDefault());
        player.connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND),
                player, CommonListenerCookie.createInitial(profile, false)) {
            @Override public void send(Packet<?> packet) {}
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        player.moveTo(12, 80, 12, 0, 0);
        world.addNewPlayer(player);
        var vehicle = (VehicleEntity) BuiltInRegistries.ENTITY_TYPE
                .get(ResourceLocation.parse("superbwarfare:t_90a")).create(world);
        if (vehicle == null) throw new AssertionError("Missing SBW vehicle");
        vehicle.moveTo(12, 80, 12, 0, 0);
        if (!world.addFreshEntity(vehicle)) throw new AssertionError("Failed to spawn vehicle");
        try {
            remember(player, 8);
            checkHistory(player, true, "walking");
            if (!player.startRiding(vehicle, true)) throw new AssertionError("Failed to board");
            vehicle.positionRider(player);
            remember(player, 1);
            checkHistory(player, false, "boarding");
            if (PlayerBody.forHits(player) != null || BodyTrace.forShot(vehicle, vehicle.getBoundingBox()) != null)
                throw new AssertionError("Current occupant or hull got player hit zones");
            remember(player, 8);
            checkHistory(player, false, "driving");
            if (!vehicle.changeSeat(player, 1)) throw new AssertionError("Failed to change seat");
            vehicle.positionRider(player);
            remember(player, 1);
            checkHistory(player, false, "changing seats");
            player.stopRiding();
            player.moveTo(12, 80, 12, 0, 0);
            remember(player, 1);
            checkHistory(player, false, "dismounting");
            remember(player, 8);
            checkHistory(player, true, "walking again");
            System.out.println("PRONE PASS seat history TaCZ+SBW 150 ms");
        } finally {
            if (player.isPassenger()) player.stopRiding();
            vehicle.discard();
            player.discard();
        }
    }
}

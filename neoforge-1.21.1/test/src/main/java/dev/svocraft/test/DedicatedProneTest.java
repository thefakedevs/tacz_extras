package dev.svocraft.test;

import com.mojang.authlib.GameProfile;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.UUID;

/** Dedicated-side smoke test in a disposable, loopback-only flat world. */
@Mod(value = "svotestextras", dist = Dist.DEDICATED_SERVER)
public final class DedicatedProneTest {
    public DedicatedProneTest() {
        if (Boolean.getBoolean("svo.prone.dedicated") || Boolean.getBoolean("svo.pickup.dedicated"))
            NeoForge.EVENT_BUS.addListener(this::start);
    }

    private void start(ServerStartedEvent event) {
        var server = event.getServer();
        if (!server.getLocalIp().equals("127.0.0.1") || !server.getWorldData().getLevelName().equals("prone-test")) {
            throw new IllegalStateException("Only a local prone test world can run this probe");
        }
        try {
            var world = server.overworld();
            if (Boolean.getBoolean("svo.pickup.dedicated")) {
                PickupPassengerChecks.run(server);
                return;
            }
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
                world.setBlockAndUpdate(new BlockPos(x, 79, z), Blocks.STONE.defaultBlockState());
                for (int y = 80; y < 84; y++)
                    world.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
            }
            var player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "ProneProbe"));
            player.moveTo(.5, 80, .5, 0, 0);
            world.addNewPlayer(player);
            player.setForcedPose(Pose.SWIMMING);
            player.setPose(Pose.SWIMMING);
            player.setOnGround(true);
            player.getInventory().setItem(0, ItemStack.EMPTY);
            ProneChecks.run(player, "empty");
            player.getInventory().setItem(0, GunItemBuilder.create().setId(ResourceLocation.parse("tacz:ak74m"))
                    .setFireMode(FireMode.AUTO).build(player.registryAccess()));
            ProneChecks.run(player, "armed");
            if (net.neoforged.fml.ModList.get().isLoaded("playerrevive")) {
                player.setForcedPose(null);
                player.setPose(Pose.STANDING);
                team.creative.playerrevive.server.PlayerReviveServer.startBleeding(player, player.damageSources().generic());
                if (player.getPose() != Pose.STANDING || player.getForcedPose() != null
                        || !io.github.thefakedevs.taczextras.gameplay.body.PlayerBody.isProne(player))
                    throw new AssertionError("Downed bullet zones must not force a pose");
                // Cover both the initial upright bounding box and the later low pose.
                ProneChecks.run(player, "wounded-armed");
                player.setPose(Pose.SWIMMING);
                player.getInventory().setItem(0, ItemStack.EMPTY);
                ProneChecks.run(player, "wounded");
                team.creative.playerrevive.server.PlayerReviveServer.revive(player);
                if (player.getForcedPose() != null) throw new AssertionError("Forced pose after revival");
            }
            player.setForcedPose(null);
            player.setPose(Pose.STANDING);
            player.getInventory().setItem(0, ItemStack.EMPTY);
            ProneChecks.upright(player, "standing");
            player.getInventory().setItem(0, GunItemBuilder.create().setId(ResourceLocation.parse("tacz:ak74m"))
                    .setFireMode(FireMode.AUTO).build(player.registryAccess()));
            ProneChecks.upright(player, "standing-armed");
            player.getInventory().setItem(0, GunItemBuilder.create().setId(ResourceLocation.parse("tacz:glock_17"))
                    .setFireMode(FireMode.SEMI).build(player.registryAccess()));
            ProneChecks.upright(player, "standing-pistol");
            player.getInventory().setItem(0, new ItemStack(com.atsuishio.superbwarfare.init.ModItems.AK_47.get()));
            ProneChecks.upright(player, "standing-sbw");
            ProneChecks.compatibility(player);
            System.out.println("PRONE DEDICATED DONE");
        } catch (Throwable t) {
            System.err.println(Boolean.getBoolean("svo.pickup.dedicated") ? "PICKUP DEDICATED FAILED" : "PRONE DEDICATED FAILED");
            t.printStackTrace();
        } finally {
            server.halt(false);
        }
    }
}

package dev.svocraft.test;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.client.sound.SoundPlayManager;
import com.tacz.guns.config.common.GunConfig;
import com.tacz.guns.sound.SoundManager;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Tests the real client SoundData path and the packet produced by the integrated server. */
public final class SoundTest {
    private record Case(String path, float fireVolume, float quietVolume, int radius, float quietMultiplier) {
        ResourceLocation id() { return ResourceLocation.fromNamespaceAndPath("tacz", path); }
    }

    private static final Case[] CASES = {
            new Case("ai_awp", 1.20f, 0.78f, 768, 1.3f),
            new Case("glock_17", 0.40f, 0.18f, 256, 0.3f),
            new Case("m1911", 0.40f, 0.18f, 256, 0.3f),
            new Case("sks_tactical", 0.96f, 0.48f, 614, 0.8f),
            new Case("ump45", 0.56f, 0.30f, 358, 0.5f),
            new Case("ak47", 0.80f, 0.60f, 512, 1f)
    };
    private record Expected(String test, float volume, int radius) {}
    private static final ThreadLocal<Expected> PENDING = new ThreadLocal<>();
    private static CompletableFuture<Void> remote;
    private static boolean done;

    private static void expect(String test, float volume, int radius, Runnable play) {
        PENDING.set(new Expected(test, volume, radius));
        try {
            play.run();
            if (PENDING.get() != null) throw new AssertionError("Sound hook not reached for " + test);
        } finally {
            PENDING.remove();
        }
    }

    public static boolean capture(float volume, int radius) {
        Expected p = PENDING.get();
        if (p == null) return false;
        if (!(Math.abs(volume - p.volume) < 1e-5f) || radius != p.radius) {
            throw new AssertionError("Expected " + p + ", got volume=" + volume + " radius=" + radius);
        }
        PENDING.remove();
        return true;
    }

    public static void tick(Minecraft client, int tick) {
        if (done || tick < 30) return;
        if (remote == null) {
            ShotCoverTest.verify();
            var player = client.player;
            var inventory = player.getInventory();
            int slot = inventory.selected;
            ItemStack held = inventory.getItem(slot);
            try {
                for (Case c : CASES) {
                    var gun = GunItemBuilder.create().setId(c.id()).setCount(1).build(player.registryAccess());
                    if (gun.isEmpty()) throw new AssertionError("Missing gun " + c.path);
                    inventory.setItem(slot, gun);
                    var index = TimelessAPI.getClientGunIndex(c.id()).orElseThrow();
                    var display = index.getDefaultDisplay();
                    expect(c.path + " local", c.fireVolume, c.radius,
                            () -> SoundPlayManager.playShootSound(player, display, index.getGunData()));
                    int quietRadius = (int) (GunConfig.DEFAULT_GUN_SILENCE_SOUND_DISTANCE.get() * c.quietMultiplier);
                    expect(c.path + " local suppressed", c.quietVolume, quietRadius,
                            () -> SoundPlayManager.playSilenceSound(player, display, index.getGunData()));
                }
            } finally {
                inventory.setItem(slot, held);
            }
            UUID id = player.getUUID();
            var server = client.getSingleplayerServer();
            remote = server.submit(() -> verifyPackets(server.getPlayerList().getPlayer(id)));
        }
        if (remote.isDone()) {
            try {
                remote.join();
            } catch (CompletionException failure) {
                throw new AssertionError("Sound packet test failed", failure.getCause());
            }
            done = true;
            System.out.println("EXTRAS PASS sound");
        } else if (tick >= 150) {
            throw new AssertionError("Sound packet test timed out");
        }
    }

    private static void verifyPackets(ServerPlayer player) {
        for (Case c : CASES) {
            expect(c.path + " server", c.fireVolume, c.radius,
                    () -> SoundManager.sendSoundToNearby(player, 93, c.id(), c.id(),
                            SoundManager.SHOOT_3P_SOUND, 0.8f, 1f));
            expect(c.path + " server suppressed", c.quietVolume, 93,
                    () -> SoundManager.sendSoundToNearby(player, 93, c.id(), c.id(),
                            SoundManager.SILENCE_3P_SOUND, 0.8f, 1f));
        }
        ResourceLocation awp = CASES[0].id();
        expect("unrelated", 0.31f, 25,
                () -> SoundManager.sendSoundToNearby(player, 25, awp, awp, SoundManager.DRAW_SOUND, 0.31f, 1f));
    }
}

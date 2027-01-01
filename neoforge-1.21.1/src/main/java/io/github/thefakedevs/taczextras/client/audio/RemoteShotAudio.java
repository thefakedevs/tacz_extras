package io.github.thefakedevs.taczextras.client.audio;

import com.mojang.blaze3d.audio.SoundBuffer;
import com.tacz.guns.client.sound.GunSoundInstance;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

public final class RemoteShotAudio {
    private static final Set<ResourceLocation> MONO_SHOTS = Set.of(
            ResourceLocation.parse("tacz:fn_fal/fn_fal_silence_3p"),
            ResourceLocation.parse("tacz:svd/svd_silence_3p"),
            ResourceLocation.parse("tacz:mk20/mk20_shoot_3p"));
    // TaCZ dispatches the remote shot on the client thread. Values never hold the source entity.
    private static final Map<Entity, ShotAcoustics.Burst> BURSTS = new WeakHashMap<>();
    private static final ThreadLocal<PendingShot> PENDING = new ThreadLocal<>();

    private RemoteShotAudio() {}

    public static GunSoundInstance play(Entity source, ResourceLocation sound, Supplier<GunSoundInstance> original) {
        Minecraft mc = Minecraft.getInstance();
        if (!TaczExtrasConfig.CLIENT.spatialGunSounds.get() || mc.player == null || source == mc.player || sound == null) {
            return original.get();
        }
        Camera camera = mc.gameRenderer.getMainCamera();
        boolean hasCamera = camera.isInitialized() && camera.getEntity() != null;
        Vec3 listener = hasCamera ? camera.getPosition() : mc.player.getEyePosition();
        Vec3 muzzle = source.getEyePosition();
        var context = CollisionContext.of(hasCamera ? camera.getEntity() : mc.player);
        double obstruction = ShotCover.sample(source.level(), context, listener, muzzle);
        double cover = BURSTS.computeIfAbsent(source, ignored -> new ShotAcoustics.Burst())
                .update(obstruction, System.nanoTime());
        PendingShot previous = PENDING.get();
        PENDING.set(new PendingShot(source, sound, ShotAcoustics.at(listener.distanceTo(muzzle), cover)));
        try {
            return original.get();
        } finally {
            if (previous == null) {
                PENDING.remove();
            } else {
                PENDING.set(previous);
            }
        }
    }

    // TaCZ constructs and starts the matching SoundInstance synchronously inside this call.
    public static ShotAcoustics take(Entity source, ResourceLocation sound) {
        PendingShot pending = PENDING.get();
        if (pending == null || pending.source != source || !pending.sound.equals(sound)) {
            return null;
        }
        PENDING.remove();
        return pending.acoustics;
    }

    public static BufferVariant variant(SoundInstance sound) {
        if (sound instanceof GunSoundInstance gun && sound instanceof SpatialShot shot) {
            ShotAcoustics.Tone tone = shot.taczExtras$acousticTone();
            ResourceLocation id = gun.getRegistryName();
            boolean mono = id != null && MONO_SHOTS.contains(id);
            if (tone != null && (!tone.dry() || mono)) {
                return new BufferVariant(tone, mono);
            }
        }
        return null;
    }

    private record PendingShot(Entity source, ResourceLocation sound, ShotAcoustics acoustics) {}

    public record BufferVariant(ShotAcoustics.Tone tone, boolean mono) {
        public ResourceLocation cacheKey(ResourceLocation path) {
            return ResourceLocation.fromNamespaceAndPath("tacz_extras", "shot_audio/" + tone.step() + "/"
                    + (mono ? "mono/" : "original_channels/") + path.getNamespace() + "/" + path.getPath());
        }
    }

    public interface SpatialShot {
        ShotAcoustics.Tone taczExtras$acousticTone();
    }

    public interface ShotBuffers {
        CompletableFuture<SoundBuffer> taczExtras$shotBuffer(ResourceLocation path, BufferVariant variant);
    }
}

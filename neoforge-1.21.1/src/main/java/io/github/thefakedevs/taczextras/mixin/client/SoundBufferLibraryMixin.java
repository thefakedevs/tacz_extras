package io.github.thefakedevs.taczextras.mixin.client;

import com.mojang.blaze3d.audio.SoundBuffer;
import io.github.thefakedevs.taczextras.client.audio.RemoteShotAudio;
import io.github.thefakedevs.taczextras.client.audio.ShotPcm;
import net.minecraft.Util;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

@Mixin(SoundBufferLibrary.class)
abstract class SoundBufferLibraryMixin implements RemoteShotAudio.ShotBuffers {
    @Shadow @Final private ResourceProvider resourceManager;
    @Shadow @Final private Map<ResourceLocation, CompletableFuture<SoundBuffer>> cache;

    @Override
    public CompletableFuture<SoundBuffer> taczExtras$shotBuffer(ResourceLocation path,
                                                                RemoteShotAudio.BufferVariant variant) {
        // Keep the derived buffers in Minecraft's cache so audio reloads also clear them.
        return cache.computeIfAbsent(variant.cacheKey(path),
                key -> CompletableFuture.supplyAsync(() -> {
                    try (var input = resourceManager.open(path); var ogg = new JOrbisAudioStream(input)) {
                        ShotPcm pcm = new ShotPcm(ogg.getFormat(), variant.tone(), variant.mono());
                        return new SoundBuffer(pcm.complete(ogg.readAll()), pcm.format());
                    } catch (IOException e) {
                        throw new CompletionException(e);
                    }
                }, Util.backgroundExecutor()));
    }
}

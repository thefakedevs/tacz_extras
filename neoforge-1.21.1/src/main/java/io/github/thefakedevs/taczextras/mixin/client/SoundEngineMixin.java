package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.audio.SoundBuffer;
import io.github.thefakedevs.taczextras.client.audio.RemoteShotAudio;
import io.github.thefakedevs.taczextras.client.audio.ShotPcm;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.CompletableFuture;

@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
    @WrapOperation(method = "play", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/sounds/SoundBufferLibrary;getCompleteBuffer(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<SoundBuffer> taczExtras$filterBuffer(SoundBufferLibrary library, ResourceLocation path,
                                                                   Operation<CompletableFuture<SoundBuffer>> original,
                                                                   @Local(argsOnly = true) SoundInstance sound) {
        RemoteShotAudio.BufferVariant variant = RemoteShotAudio.variant(sound);
        if (variant == null) return original.call(library, path);
        return ((RemoteShotAudio.ShotBuffers) library).taczExtras$shotBuffer(path, variant);
    }

    @WrapOperation(method = "play", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/resources/sounds/SoundInstance;getStream(Lnet/minecraft/client/sounds/SoundBufferLibrary;Lnet/minecraft/client/resources/sounds/Sound;Z)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<AudioStream> taczExtras$filterStream(SoundInstance sound, SoundBufferLibrary library,
                                                                   Sound asset,
                                                                   boolean looping,
                                                                   Operation<CompletableFuture<AudioStream>> original) {
        RemoteShotAudio.BufferVariant variant = RemoteShotAudio.variant(sound);
        CompletableFuture<AudioStream> stream = original.call(sound, library, asset, looping);
        return variant == null ? stream : stream.thenApply(input -> ShotPcm.wrap(input, variant));
    }
}

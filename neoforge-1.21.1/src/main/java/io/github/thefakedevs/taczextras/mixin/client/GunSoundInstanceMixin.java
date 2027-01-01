package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.client.sound.GunSoundInstance;
import io.github.thefakedevs.taczextras.client.audio.RemoteShotAudio;
import io.github.thefakedevs.taczextras.client.audio.ShotAcoustics;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GunSoundInstance.class, remap = false)
abstract class GunSoundInstanceMixin extends AbstractSoundInstance implements RemoteShotAudio.SpatialShot {
    @Unique
    private ShotAcoustics.Tone taczExtras$tone;

    protected GunSoundInstanceMixin(SoundEvent event, SoundSource category, RandomSource random) {
        super(event, category, random);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void taczExtras$applyAcoustics(SoundEvent event, SoundSource category, float volume, float pitch,
                                           Entity source, int radius, ResourceLocation sound, boolean enabled,
                                           boolean relative, boolean taczSound, CallbackInfo ci) {
        if (relative) return;
        ShotAcoustics acoustics = RemoteShotAudio.take(source, sound);
        if (acoustics != null) {
            taczExtras$tone = acoustics.tone();
            this.volume *= acoustics.gain();
        }
    }

    @Override
    public ShotAcoustics.Tone taczExtras$acousticTone() {
        return taczExtras$tone;
    }
}

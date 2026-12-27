package dev.svocraft.test.mixin;

import dev.svocraft.test.ImpactTest;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ImpactSoundProbe {
    @Inject(method = "playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V",
            at = @At("HEAD"), cancellable = true, require = 1)
    private void svoTest$record(double x, double y, double z, SoundEvent sound, SoundSource source,
                                float volume, float pitch, boolean delay, CallbackInfo ci) {
        if (ImpactTest.record(sound, volume, pitch)) ci.cancel();
    }
}

package dev.svocraft.test.mixin;

import com.tacz.guns.client.sound.GunSoundInstance;
import com.tacz.guns.client.sound.SoundPlayManager;
import dev.svocraft.test.SoundTest;
import dev.svocraft.test.FeedbackTest;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SoundPlayManager.class, remap = false)
abstract class LocalSoundProbeMixin {
    // Listen after SoundData.resolveVolume. Suppress only the deliberate test shots.
    @Inject(method = "playClientSound(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/resources/ResourceLocation;"
            + "FFIZIZZ)Lcom/tacz/guns/client/sound/GunSoundInstance;", at = @At("HEAD"), cancellable = true, require = 1)
    private static void test$observe(Entity shooter, ResourceLocation id, float volume, float pitch, int radius,
                                    boolean mono, int limit, boolean track, boolean relative,
                                    CallbackInfoReturnable<GunSoundInstance> call) {
        if (FeedbackTest.capture(id) || SoundTest.capture(volume, radius)) call.setReturnValue(null);
    }
}

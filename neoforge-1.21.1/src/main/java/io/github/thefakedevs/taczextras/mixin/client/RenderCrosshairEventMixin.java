package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.client.event.RenderCrosshairEvent;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = RenderCrosshairEvent.class, remap = false)
abstract class RenderCrosshairEventMixin {
    // Don't arm the transient indicators. The normal reticle and ADS stay untouched.
    @Inject(method = {"markHitTimestamp", "markHeadShotTimestamp", "markKillTimestamp"},
            at = @At("HEAD"), cancellable = true, require = 3)
    private static void taczExtras$hideHitMarkers(CallbackInfo ci) {
        if (TaczExtrasConfig.CLIENT.hideHitMarkers.get()) ci.cancel();
    }
}

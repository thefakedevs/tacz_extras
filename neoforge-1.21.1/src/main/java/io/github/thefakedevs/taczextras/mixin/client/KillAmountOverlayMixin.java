package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.client.gui.overlay.KillAmountOverlay;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = KillAmountOverlay.class, remap = false)
abstract class KillAmountOverlayMixin {
    @Inject(method = "markTimestamp", at = @At("HEAD"), cancellable = true)
    private static void taczExtras$hideKillAmount(CallbackInfo ci) {
        if (TaczExtrasConfig.CLIENT.hideKillAmount.get()) ci.cancel();
    }
}

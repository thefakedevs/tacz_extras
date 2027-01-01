package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.client.renderer.scope.ScopeThermalRenderer;
import io.github.thefakedevs.taczextras.client.UnderbarrelSight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ScopeThermalRenderer.class, remap = false)
abstract class UnderbarrelThermalMixin {
    @Inject(method = "enabled", at = @At("HEAD"), cancellable = true)
    private static void taczExtras$ironSight(CallbackInfoReturnable<Boolean> ci) {
        if (UnderbarrelSight.selected()) ci.setReturnValue(false);
    }
}

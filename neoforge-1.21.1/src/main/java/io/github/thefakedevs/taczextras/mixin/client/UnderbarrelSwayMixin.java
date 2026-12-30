package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.thefakedevs.taczextras.client.UnderbarrelSight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.raiiiden.taczadditions.client.ScopeSwayHandler", remap = false)
abstract class UnderbarrelSwayMixin {
    @ModifyExpressionValue(method = "onComputeCameraAngles", require = 0, at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/api/item/IGun;getAimingZoom(Lnet/minecraft/world/item/ItemStack;)F"))
    private static float taczExtras$useActiveZoom(float zoom) {
        return UnderbarrelSight.zoom(zoom);
    }
}

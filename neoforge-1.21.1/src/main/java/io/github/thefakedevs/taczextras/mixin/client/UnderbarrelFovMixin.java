package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.tacz.guns.client.event.CameraSetupEvent;
import io.github.thefakedevs.taczextras.client.UnderbarrelSight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = CameraSetupEvent.class, remap = false)
abstract class UnderbarrelFovMixin {
    @ModifyExpressionValue(method = "applyScopeMagnification", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/api/item/IGun;getAimingZoom(Lnet/minecraft/world/item/ItemStack;)F"))
    private static float taczExtras$worldZoom(float zoom) {
        return UnderbarrelSight.zoom(zoom);
    }

    @ModifyArg(method = "applyGunModelFovModifying", index = 2,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(FFF)F"))
    private static float taczExtras$modelZoom(float fov) {
        return UnderbarrelSight.modelFov(fov);
    }
}

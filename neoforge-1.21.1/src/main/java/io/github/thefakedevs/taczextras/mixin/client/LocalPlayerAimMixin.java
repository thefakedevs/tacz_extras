package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.tacz.guns.client.gameplay.LocalPlayerAim;
import io.github.thefakedevs.taczextras.client.UnderbarrelView;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = LocalPlayerAim.class, remap = false)
abstract class LocalPlayerAimMixin {
    // Keep hold/toggle state in TaCZ so releasing aim during the animation also works.
    @ModifyReturnValue(method = "getClientAimingProgress", at = @At("RETURN"))
    private float taczExtras$lowerForGrenade(float progress, float partialTick) {
        return progress * UnderbarrelView.aimWeight(partialTick);
    }

    // Let TaCZ check reload state, script locks and weapon-specific settings.
    @ModifyExpressionValue(method = "shouldBlockAim", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/resource/pojo/data/gun/GunData;isForceAimExitOnReload()Z"))
    private boolean taczExtras$exitAimOnReload(boolean forceForGun) {
        return forceForGun || TaczExtrasConfig.CLIENT.reloadCancelsAim.get();
    }
}

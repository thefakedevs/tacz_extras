package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.tacz.guns.client.gameplay.LocalPlayerAim;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = LocalPlayerAim.class, remap = false)
abstract class LocalPlayerAimMixin {
    // Let TaCZ check reload state, script locks and weapon-specific settings.
    @ModifyExpressionValue(method = "shouldBlockAim", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/resource/pojo/data/gun/GunData;isForceAimExitOnReload()Z"))
    private boolean taczExtras$exitAimOnReload(boolean forceForGun) {
        return forceForGun || TaczExtrasConfig.CLIENT.reloadCancelsAim.get();
    }
}

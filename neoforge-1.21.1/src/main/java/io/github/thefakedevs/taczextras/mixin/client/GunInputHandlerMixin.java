package io.github.thefakedevs.taczextras.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.tacz.guns.client.input.GunInputHandler;
import com.tacz.guns.client.input.ReloadKey;
import io.github.thefakedevs.taczextras.client.UnderbarrelClient;
import net.neoforged.neoforge.client.event.InputEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GunInputHandler.class, remap = false)
abstract class GunInputHandlerMixin {
    @Inject(method = "onKeyPress", at = @At("HEAD"), cancellable = true)
    private static void taczExtras$prioritizeUnderbarrelReload(InputEvent.Key event, CallbackInfo callback) {
        if (UnderbarrelClient.takesReloadKey(event)) callback.cancel();
    }

    // Cancel only TaCZ's press handler. SBW must still receive its own reload input.
    @Inject(method = "onPress", at = @At("HEAD"), cancellable = true)
    private static void taczExtras$leaveVehicleReloadAlone(InputConstants.Key key, CallbackInfo ci) {
        if (ReloadKey.RELOAD_KEY.isActiveAndMatches(key) && UnderbarrelClient.vehicleBlocksRifle()) ci.cancel();
    }
}

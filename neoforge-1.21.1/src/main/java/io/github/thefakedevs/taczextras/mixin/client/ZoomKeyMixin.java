package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.client.input.ZoomKey;
import io.github.thefakedevs.taczextras.client.UnderbarrelSight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ZoomKey.class, remap = false)
abstract class ZoomKeyMixin {
    @Inject(method = "onZoomPress", cancellable = true, at = @At(value = "INVOKE",
            target = "Lnet/neoforged/neoforge/network/PacketDistributor;sendToServer("
                    + "Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;"
                    + "[Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V"))
    private static void taczExtras$nextSight(CallbackInfoReturnable<Boolean> ci) {
        if (UnderbarrelSight.consumeSwitch()) ci.setReturnValue(true);
    }
}

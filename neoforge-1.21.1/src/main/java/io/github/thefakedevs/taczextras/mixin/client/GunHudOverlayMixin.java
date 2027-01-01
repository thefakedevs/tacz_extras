package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.client.gui.overlay.GunHudOverlay;
import io.github.thefakedevs.taczextras.client.UnderbarrelClient;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GunHudOverlay.class, remap = false)
abstract class GunHudOverlayMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void taczExtras$leaveVehicleHudClear(CallbackInfo ci) {
        if (UnderbarrelClient.vehicleBlocksRifle()) ci.cancel();
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)I"))
    private int taczExtras$underbarrelHud(GuiGraphics gui, Font font, String version, int x, int y, int color) {
        UnderbarrelClient.drawHud(gui, font, x, y);
        return 0;
    }
}

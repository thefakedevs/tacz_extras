package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.thefakedevs.taczextras.client.UnderbarrelSight;
import io.github.thefakedevs.taczextras.client.UnderbarrelView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Leave the wheel and support hand alone when not looking through the variable optic. */
@Pseudo
@Mixin(targets = "com.raiiiden.taczadditions.client.VariableZoomState", remap = false)
abstract class UnderbarrelVariableZoomMixin {
    @ModifyReturnValue(method = "isSweeping", at = @At("RETURN"), require = 0)
    private static boolean taczExtras$allowScroll(boolean sweeping) {
        return sweeping && !UnderbarrelSight.selected() && UnderbarrelView.aimWeight(1) == 1;
    }
}

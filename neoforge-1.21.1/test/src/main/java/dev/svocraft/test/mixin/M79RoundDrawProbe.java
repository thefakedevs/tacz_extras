package dev.svocraft.test.mixin;

import dev.svocraft.test.UnderbarrelTest;
import io.github.thefakedevs.taczextras.client.UnderbarrelView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = UnderbarrelView.class, remap = false)
abstract class M79RoundDrawProbe {
    @Inject(method = "drawM79Round", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lsoftware/bernie/geckolib/renderer/GeoRenderer;renderCube(Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lsoftware/bernie/geckolib/cache/object/GeoCube;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private static void trackRound(CallbackInfo ci) {
        UnderbarrelTest.drewGrenade(false);
    }
}

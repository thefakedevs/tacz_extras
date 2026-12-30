package dev.svocraft.test.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.svocraft.test.CrouchProbe;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelPart.class)
abstract class CrouchMeasure {
    @Shadow @Final private List<ModelPart.Cube> cubes;

    @Inject(method = "translateAndRotate", at = @At("TAIL"))
    private void measureCrouch(PoseStack stack, CallbackInfo ci) {
        if (CrouchProbe.measuring) CrouchProbe.measure((ModelPart)(Object)this, stack, cubes);
    }
}

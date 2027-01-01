package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.tacz.guns.client.event.FirstPersonRenderGunEvent;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.util.math.MathUtil;
import io.github.thefakedevs.taczextras.client.UnderbarrelSight;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(value = FirstPersonRenderGunEvent.class, remap = false)
abstract class UnderbarrelSightMixin {
    @Shadow
    private static Matrix4f getPositioningNodeInverse(List<BedrockPart> path) {
        throw new AssertionError();
    }

    @ModifyExpressionValue(method = "applyFirstPersonPositioningTransform", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/client/event/FirstPersonRenderGunEvent;getPositioningNodeInverse("
                    + "Ljava/util/List;Lorg/joml/Vector3f;I)Lorg/joml/Matrix4f;"))
    private static Matrix4f taczExtras$sight(Matrix4f sight, @Local(argsOnly = true) BedrockGunModel model,
                                            @Local(argsOnly = true) ItemStack stack) {
        float weight = UnderbarrelSight.blend();
        if (weight == 0 || !Underbarrel.installed(stack)) return sight;
        var path = UnderbarrelSight.sightPath(model);
        if (path != null) MathUtil.applyMatrixLerp(sight, getPositioningNodeInverse(path), sight, weight);
        return sight;
    }
}

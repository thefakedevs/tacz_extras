package io.github.thefakedevs.taczextras.mixin.common;

import com.tacz.guns.block.entity.TargetBlockEntity;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = TargetBlockEntity.class, remap = false)
abstract class TargetBlockEntityMixin {
    @ModifyConstant(method = "hit", constant = @Constant(floatValue = 16.0F), allow = 1)
    private float taczExtras$targetVolumeDivisor(float original) {
        var config = TaczExtrasConfig.COMMON;
        return config.enableTargetSoundPatch.get() ? config.targetSoundDistanceDivisor.get().floatValue() : original;
    }
}

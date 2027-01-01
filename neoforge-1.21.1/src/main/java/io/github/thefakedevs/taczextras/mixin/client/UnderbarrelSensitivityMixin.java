package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.util.math.MathUtil;
import io.github.thefakedevs.taczextras.client.UnderbarrelSight;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = MathUtil.class, remap = false)
abstract class UnderbarrelSensitivityMixin {
    @WrapMethod(method = "zoomSensitivityRatio")
    private static double taczExtras$sightSensitivity(double current, double base, double coefficient,
                                                      Operation<Double> original) {
        return original.call(UnderbarrelSight.sensitivityFov(current, base), base, coefficient);
    }
}

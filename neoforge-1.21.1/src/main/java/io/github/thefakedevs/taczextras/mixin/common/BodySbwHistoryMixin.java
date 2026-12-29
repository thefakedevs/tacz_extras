package io.github.thefakedevs.taczextras.mixin.common;

import com.atsuishio.superbwarfare.tools.HitboxHelper;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.thefakedevs.taczextras.gameplay.body.BodyTrace;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(value = HitboxHelper.class, remap = false)
abstract class BodySbwHistoryMixin {
    @ModifyExpressionValue(method = "onPlayerTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private AABB taczExtras$savePose(AABB box, Player player) {
        return BodyTrace.remember(box, player);
    }
}

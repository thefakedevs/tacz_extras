package io.github.thefakedevs.taczextras.mixin.common;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import com.atsuishio.superbwarfare.world.phys.EntityResult;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody;
import io.github.thefakedevs.taczextras.gameplay.body.BodyTrace;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = ProjectileEntity.class, remap = false)
abstract class BodySbwMixin {
    @Inject(method = "getHitResult", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/AABB;clip(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Ljava/util/Optional;"),
            cancellable = true)
    private void taczExtras$bodyHit(Entity target, Vec3 start, Vec3 end,
            CallbackInfoReturnable<EntityResult> cir, @Local AABB box) {
        if (((ProjectileEntity) (Object) this).isBeast()) return;
        PlayerBody body = BodyTrace.forShot(target, box);
        if (body == null) return;
        PlayerBody.Hit hit = body.clip(box.getBottomCenter(), start, end, 0);
        cir.setReturnValue(hit == null ? null : new EntityResult(target, hit.location(), hit.head(), hit.leg()));
    }
}

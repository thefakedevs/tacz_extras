package io.github.thefakedevs.taczextras.mixin.common;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.EntityUtil;
import io.github.thefakedevs.taczextras.gameplay.PickupPassengerCover;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody;
import io.github.thefakedevs.taczextras.gameplay.body.BodyTrace;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(value = EntityUtil.class, remap = false)
abstract class BodyTaczMixin {
    // Use the physical hull even in the segment before a rider or when a segment starts inside the broad AABB.
    @ModifyExpressionValue(method = "getHitResult", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/AABB;clip(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Ljava/util/Optional;"))
    private static Optional<Vec3> taczExtras$pickupCover(Optional<Vec3> hit, Projectile bullet, Entity target,
            Vec3 start, Vec3 end) {
        if (!(bullet instanceof EntityKineticBullet) || !(target instanceof VehicleEntity vehicle)
                || !PickupPassengerCover.hasExposedPassengers(vehicle) || vehicle.enableAABB()) return hit;
        if (bullet instanceof PickupPassengerCover.Flight flight && flight.taczExtras$hasHitPickup(vehicle))
            return Optional.empty();
        return PickupPassengerCover.clip(vehicle.getOBBs(), hit, start, end);
    }

    // At clip, TaCZ has already applied target filtering, team rules and latency correction.
    @Inject(method = "getHitResult", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/AABB;clip(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Ljava/util/Optional;"),
            cancellable = true)
    private static void taczExtras$bodyHit(Projectile bullet, Entity target, Vec3 start, Vec3 end,
            CallbackInfoReturnable<EntityKineticBullet.EntityResult> cir, @Local AABB box) {
        if (!(bullet instanceof EntityKineticBullet)) return;
        PlayerBody body = BodyTrace.forShot(target, box);
        if (body == null) return;
        PlayerBody.Hit hit = body.clip(box.getBottomCenter(), start, end, 0);
        cir.setReturnValue(hit == null ? null : new EntityKineticBullet.EntityResult(target, hit.location(), hit.head()));
    }
}

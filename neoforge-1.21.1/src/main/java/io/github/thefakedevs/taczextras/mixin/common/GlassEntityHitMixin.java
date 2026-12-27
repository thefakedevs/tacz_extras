package io.github.thefakedevs.taczextras.mixin.common;

import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.EntityUtil;
import io.github.thefakedevs.taczextras.gameplay.GlassFlight;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = EntityUtil.class, remap = false)
abstract class GlassEntityHitMixin {
    // A large target can straddle the glass. Exclude it before the nearest-hit selection.
    @Inject(method = "getHitResult", at = @At("HEAD"), cancellable = true)
    private static void taczExtras$skipRepeat(Projectile bullet, Entity entity, Vec3 start, Vec3 end,
                                              CallbackInfoReturnable<EntityKineticBullet.EntityResult> cir) {
        if (bullet instanceof GlassFlight flight && flight.taczExtras$alreadyHit(entity)) cir.setReturnValue(null);
    }
}

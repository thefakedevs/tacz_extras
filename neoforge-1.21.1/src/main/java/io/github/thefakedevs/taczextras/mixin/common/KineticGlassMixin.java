package io.github.thefakedevs.taczextras.mixin.common;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.TacHitResult;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.gameplay.GlassFlight;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Set;

@Mixin(value = EntityKineticBullet.class, remap = false)
abstract class KineticGlassMixin implements GlassFlight {
    @Shadow private boolean explosion;
    @Shadow private float shotDamageMultiplier;
    @Shadow private int pierce;

    @Unique private Vec3 taczExtras$start;
    @Unique private Vec3 taczExtras$end;
    @Unique private BlockPos taczExtras$broken;
    @Unique private Set<Entity> taczExtras$hits;
    @Unique private int taczExtras$panes;

    @Override public void taczExtras$shattered(BlockPos pos) {
        if (!explosion && taczExtras$end != null) taczExtras$broken = pos;
    }

    /** Repeat TaCZ's native block + entity trace over the remaining segment only.
     * The outer tick still moves the bullet and applies gravity/drag exactly once. */
    @WrapMethod(method = "onBulletTick", remap = false)
    private void taczExtras$trace(Operation<Void> original) {
        if (explosion) {
            original.call();
            return;
        }
        try {
            int previous;
            do {
                previous = taczExtras$panes;
                taczExtras$broken = null;
                original.call();
            } while (taczExtras$panes > previous && taczExtras$start.distanceToSqr(taczExtras$end) > 1.0e-12);
        } finally {
            taczExtras$start = taczExtras$end = null;
            taczExtras$broken = null;
            taczExtras$hits = null;
            taczExtras$panes = 0;
        }
    }

    @ModifyExpressionValue(method = "onBulletTick", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/entity/EntityKineticBullet;position()Lnet/minecraft/world/phys/Vec3;", ordinal = 1))
    private Vec3 taczExtras$remainingFrom(Vec3 position) {
        return taczExtras$start == null ? position : taczExtras$start;
    }

    @ModifyExpressionValue(method = "onBulletTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;add(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 taczExtras$originalEnd(Vec3 end) {
        if (explosion) return end;
        if (taczExtras$end == null) taczExtras$end = end;
        return taczExtras$end;
    }

    // Only the ordinary impact discard. The first call belongs to explosive rounds.
    @WrapOperation(method = "onHitBlock", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/entity/EntityKineticBullet;discard()V", ordinal = 1))
    private void taczExtras$afterImpact(EntityKineticBullet bullet, Operation<Void> discard,
                                        @Local(argsOnly = true) BlockHitResult hit) {
        if (taczExtras$broken == null || !taczExtras$broken.equals(hit.getBlockPos()) || bullet.isRemoved()
                || taczExtras$panes >= 16 || !TaczExtrasConfig.COMMON.glassPenetration.get()
                || !bullet.level().getBlockState(taczExtras$broken).getCollisionShape(bullet.level(), taczExtras$broken).isEmpty()) {
            discard.call(bullet);
            return;
        }
        taczExtras$panes++;
        shotDamageMultiplier *= (float) (1.0 - TaczExtrasConfig.COMMON.glassDamageLoss.get());
        // The block no longer exists. No extra offset that could skip a target touching the pane.
        taczExtras$start = hit.getLocation();
    }

    @Inject(method = "onHitEntity", at = @At("HEAD"))
    private void taczExtras$remember(TacHitResult hit, Vec3 start, Vec3 end, CallbackInfo ci) {
        if (pierce <= 1 || explosion) return;
        if (taczExtras$hits == null) taczExtras$hits = new HashSet<>();
        taczExtras$hits.add(hit.getEntity());
    }

    @Override public boolean taczExtras$alreadyHit(Entity target) {
        return taczExtras$start != null && taczExtras$hits != null && taczExtras$hits.contains(target);
    }
}

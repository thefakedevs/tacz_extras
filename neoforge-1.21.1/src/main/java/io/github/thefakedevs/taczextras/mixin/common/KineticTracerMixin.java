package io.github.thefakedevs.taczextras.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.TacHitResult;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.gameplay.TracerBroadcast;
import io.github.thefakedevs.taczextras.network.TracerSegments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EntityKineticBullet.class, remap = false)
abstract class KineticTracerMixin {
    @Shadow private boolean explosion;
    @Unique private Vec3 taczExtras$lastEntityHit;
    @Unique private Vec3 taczExtras$terminalHit;
    @Unique private double taczExtras$muzzleRemaining = TracerSegments.MUZZLE_CLEARANCE;
    @Unique private TracerSegments.Style taczExtras$style;

    @Inject(method = "onHitEntity", at = @At("HEAD"))
    private void taczExtras$lastEntity(TacHitResult hit, Vec3 start, Vec3 end, CallbackInfo ci) {
        taczExtras$lastEntityHit = hit.getLocation();
    }

    // Ordinal 0 is explosive fuse expiry. Ordinal 1 exhausts entity penetration.
    @Inject(method = "onBulletTick", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/entity/EntityKineticBullet;discard()V", ordinal = 1))
    private void taczExtras$terminalEntity(CallbackInfo ci) {
        taczExtras$terminalHit = taczExtras$lastEntityHit;
    }

    @Inject(method = "onHitBlock", at = @At("RETURN"))
    private void taczExtras$terminalBlock(BlockHitResult hit, Vec3 start, Vec3 end, CallbackInfo ci) {
        EntityKineticBullet bullet = (EntityKineticBullet) (Object) this;
        if (bullet.isRemoved() && hit.getType() == HitResult.Type.BLOCK) {
            taczExtras$terminalHit = hit.getLocation();
        }
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/entity/EntityKineticBullet;setPos(DDD)V"))
    private void taczExtras$confirmedMovement(EntityKineticBullet bullet, double x, double y, double z,
                                               Operation<Void> move) {
        Vec3 start = bullet.position();
        Vec3 terminal = taczExtras$terminalHit;
        taczExtras$terminalHit = taczExtras$lastEntityHit = null;
        move.call(bullet, x, y, z);

        // TaCZ still moves the entity for the rest of the tick after discarding it on impact.
        if (!(bullet.level() instanceof ServerLevel level) || explosion || !bullet.isTracerAmmo()
                || !(TaczExtrasConfig.COMMON.sendShooterTracers.get()
                    || TaczExtrasConfig.COMMON.sendObserverTracers.get())) return;
        Vec3 end = bullet.isRemoved() ? terminal : bullet.position();
        if (end == null || start.distanceToSqr(end) < 1.0e-12) return;
        double trim = taczExtras$muzzleRemaining;
        if (trim > 0) taczExtras$muzzleRemaining = Math.max(0, trim - start.distanceTo(end));

        ServerPlayer shooter = bullet.getOwner() instanceof ServerPlayer player && player.serverLevel() == level
                ? player : null;
        if (taczExtras$style == null) taczExtras$style = taczExtras$classifyTracer(bullet);
        TracerBroadcast.queue(level, shooter, new TracerSegments.Segment(bullet.getId(), bullet.tickCount, start, end,
                taczExtras$style, trim, true));
    }

    @Unique
    private static TracerSegments.Style taczExtras$classifyTracer(EntityKineticBullet bullet) {
        int bulletAmount = TimelessAPI.getCommonGunIndex(bullet.getGunId())
                .map(index -> index.getGunData().getBulletData().getBulletAmount()).orElse(1);
        if (bulletAmount > 1) return TracerSegments.Style.PELLET;
        var ammo = bullet.getAmmoId();
        if (ammo != null && ammo.getNamespace().equals("tacz")) {
            return switch (ammo.getPath()) {
                case "762x54", "308", "338", "30_06", "792x57", "45_70", "50bmg" -> TracerSegments.Style.HEAVY_RIFLE;
                case "22wmr", "46x30", "57x28", "9mm", "545x39", "556x45", "58x42" -> TracerSegments.Style.LIGHT;
                default -> TracerSegments.Style.STANDARD;
            };
        }
        return TracerSegments.Style.STANDARD;
    }
}

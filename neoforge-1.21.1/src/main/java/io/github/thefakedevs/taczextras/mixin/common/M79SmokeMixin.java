package io.github.thefakedevs.taczextras.mixin.common;

import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import com.atsuishio.superbwarfare.item.gun.launcher.M79Item;
import com.atsuishio.superbwarfare.tools.ParticleTool;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = M79Item.class, remap = false)
abstract class M79SmokeMixin {
    // SBW broadcasts a CLOUD burst just in front of the camera separately from the projectile trail.
    @WrapOperation(method = "shootBullet", at = @At(value = "INVOKE",
            target = "Lcom/atsuishio/superbwarfare/tools/ParticleTool;sendParticle("
                    + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/particles/ParticleOptions;DDDIDDDDZ)V"))
    private void taczExtras$muzzleCloud(ServerLevel level, ParticleOptions particle, double x, double y, double z,
                                       int count, double dx, double dy, double dz, double speed, boolean force,
                                       Operation<Void> original, @Local(argsOnly = true) ShootParameters shot) {
        if (!Underbarrel.isLaunching(shot.shooter)) {
            original.call(level, particle, x, y, z, count, dx, dy, dz, speed, force);
            return;
        }
        for (var viewer : level.players()) {
            if (viewer != shot.shooter) {
                ParticleTool.sendParticle(level, particle, x, y, z, count, dx, dy, dz, speed, force, viewer);
            }
        }
    }
}

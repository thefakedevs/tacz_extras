package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.client.particle.HitSurfaceParticleSpawner;
import com.tacz.guns.compat.sable.SableCompat;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.gameplay.BulletImpactEffects;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = HitSurfaceParticleSpawner.class, remap = false)
public abstract class HitSurfaceParticleSpawnerMixin {
    // TaCZ has validated the confirmed dry-surface hit before calling this method.
    @Inject(method = "spawn", at = @At("HEAD"))
    private static void taczExtras$distantBurst(ClientLevel level, Vec3 hit, Direction face, BlockPos pos,
                                               String ammo, String gun, String display, boolean incendiary,
                                               CallbackInfo ci) {
        BulletImpactEffects.spawnDistantBurst(level, pos, hit, SableCompat.worldNormal(level, pos, face));
    }

    // TaCZ now handles debris itself. Honor a lower pack-specific count, e.g. one fragment per pellet.
    @Inject(method = "getAmmoBlockParticleCount", at = @At("RETURN"), cancellable = true, require = 1)
    private static void taczExtras$count(String ammo, CallbackInfoReturnable<Integer> cir) {
        if (!TaczExtrasConfig.COMMON.enableBulletImpactPatch.get()) return;
        int limit = TaczExtrasConfig.COMMON.enableBulletHitParticles.get()
                ? TaczExtrasConfig.COMMON.bulletHitParticleCount.get() : 0;
        Integer requested = cir.getReturnValue();
        cir.setReturnValue(requested == null ? limit : Math.min(limit, requested));
    }

    // Only replace the standard fragments. TaCZ owns incendiaries and extra pack effects.
    @Inject(method = "spawnBlockParticles", at = @At("HEAD"), cancellable = true, require = 1)
    private static void taczExtras$sparks(ParticleEngine engine, RandomSource random, BlockState state,
                                          Vec3 hit, Vec3 normal, Integer count, boolean incendiary, CallbackInfo ci) {
        if (!TaczExtrasConfig.COMMON.enableBulletImpactPatch.get() || incendiary
                || !BulletImpactEffects.isMetal(BulletImpactEffects.material(state))) return;
        if (count != null && count > 0) {
            BulletImpactEffects.spawnSparks(engine, random, hit, normal, count);
        }
        ci.cancel();
    }
}

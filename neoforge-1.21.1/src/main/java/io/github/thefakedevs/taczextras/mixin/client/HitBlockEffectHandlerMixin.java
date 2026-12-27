package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.client.particle.HitBlockEffectHandler;
import com.tacz.guns.compat.sable.SableCompat;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.gameplay.BulletImpactEffects;
import io.github.thefakedevs.taczextras.registry.ModSounds;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = HitBlockEffectHandler.class, remap = false)
public abstract class HitBlockEffectHandlerMixin {
    @Shadow
    private static boolean canHearHitBlockStepSound(double x, double y, double z) {
        throw new AssertionError();
    }

    @Shadow
    private static boolean canPlayStepSound(ClientLevel level, SoundEvent event) {
        throw new AssertionError();
    }

    // TaCZ has already excluded target blocks. Water may have an empty collision shape,
    // so detect it before the dry-surface shape test and skip the bullet-hole decal.
    @Inject(method = "handle", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/client/particle/HitBlockEffectHandler;shouldRemove(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/Vec3;)Z"),
            cancellable = true, require = 1)
    private static void taczExtras$water(ClientLevel level, Vec3 localHit, Direction direction, BlockPos pos,
                                         String ammo, String gun, String display, boolean incendiary, CallbackInfo ci) {
        if (!TaczExtrasConfig.COMMON.enableBulletImpactPatch.get() || !BulletImpactEffects.isWaterImpact(level, pos)) {
            return;
        }

        if (TaczExtrasConfig.COMMON.enableWaterImpactEffects.get()) {
            Vec3 hit = SableCompat.toWorldPosition(level, localHit);
            BulletImpactEffects.spawnSplash(level, hit);
            if (TaczExtrasConfig.COMMON.enableBulletHitSounds.get()
                    && canHearHitBlockStepSound(hit.x, hit.y, hit.z)
                    && canPlayStepSound(level, ModSounds.BULLET_HIT_WATER.get())) {
                BulletImpactEffects.playWaterSound(level, hit);
            }
        }
        ci.cancel();
    }

    // Keep TaCZ's distance and same-sound-per-tick checks before replacing the step sound.
    @Inject(method = "playHitBlockStepSound", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/SoundType;getVolume()F"),
            cancellable = true, require = 1)
    private static void taczExtras$material(ClientLevel level, BlockState state, double x, double y, double z,
                                            CallbackInfo ci) {
        if (!TaczExtrasConfig.COMMON.enableBulletImpactPatch.get()) return;
        if (TaczExtrasConfig.COMMON.enableBulletHitSounds.get()) {
            BulletImpactEffects.playMaterialHit(level, BulletImpactEffects.material(state), x, y, z);
        }
        ci.cancel();
    }
}

package io.github.thefakedevs.taczextras.gameplay;

import com.tacz.guns.config.client.RenderConfig;
import io.github.thefakedevs.taczextras.client.particle.ImpactDustParticle;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.network.TracerSegments;
import io.github.thefakedevs.taczextras.registry.ModParticles;
import io.github.thefakedevs.taczextras.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Client effects driven by TaCZ's own hit packet, including hits from other players. */
public final class BulletImpactEffects {
    private static final double MIN_DISTANT_BURST = 64;
    private static final int MAX_DISTANT_BURSTS_PER_TICK = 8;
    private static final float MAX_DUST_SCALE = 1.5f;
    private static long distantBurstTick = Long.MIN_VALUE;
    private static int distantBursts;

    private BulletImpactEffects() {}

    public static boolean isWaterImpact(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return !state.isAir() && (state.getFluidState().is(FluidTags.WATER)
                || level.getFluidState(pos.above()).is(FluidTags.WATER));
    }

    // Match TaCZ's own step-sound lookup. Its particle callback has no block position or entity.
    @SuppressWarnings("deprecation")
    public static SoundType material(BlockState state) {
        return state.getSoundType();
    }

    public static boolean isMetal(SoundType sound) {
        return sound == SoundType.METAL || sound == SoundType.ANVIL || sound == SoundType.CHAIN
                || sound == SoundType.COPPER || sound == SoundType.NETHERITE_BLOCK;
    }

    public static void playMaterialHit(ClientLevel level, SoundType sound, double x, double y, double z) {
        SoundEvent sample = isMetal(sound) ? ModSounds.BULLET_HIT_METAL.get() : ModSounds.BULLET_HIT_GENERIC.get();
        float pitch = 0.8f + level.random.nextFloat() * 0.4f;
        float volume = volume(level.random);
        level.playLocalSound(x, y, z, sound.getHitSound(), SoundSource.BLOCKS, volume * 0.7f, pitch, false);
        level.playLocalSound(x, y, z, sample, SoundSource.BLOCKS, volume, pitch, false);
    }

    public static void playWaterSound(ClientLevel level, Vec3 hit) {
        level.playLocalSound(hit.x, hit.y, hit.z, ModSounds.BULLET_HIT_WATER.get(), SoundSource.BLOCKS,
                volume(level.random), 0.9f + level.random.nextFloat() * 0.2f, false);
    }

    private static float volume(RandomSource random) {
        return (0.8f + random.nextFloat() * 0.2f) * TaczExtrasConfig.COMMON.bulletHitSoundVolume.get().floatValue();
    }

    public static void spawnSplash(ClientLevel level, Vec3 hit) {
        if (!RenderConfig.HIT_PARTICLE_ENABLE.get()) return;
        Minecraft mc = Minecraft.getInstance();
        int maxDistance = RenderConfig.HIT_PARTICLE_MAX_DISTANCE.get();
        if (maxDistance > 0 && (mc.player == null || mc.player.distanceToSqr(hit) > (double) maxDistance * maxDistance)) {
            return;
        }

        // Water effects have their own switch, independent of dry-surface fragments.
        int count = Math.max(TaczExtrasConfig.COMMON.bulletHitParticleCount.get(), 1);
        RandomSource random = level.random;
        for (int i = 0; i < count * 2; i++) {
            mc.particleEngine.createParticle(ParticleTypes.SPLASH, hit.x + random.nextGaussian() * 0.2,
                    hit.y + random.nextGaussian() * 0.1, hit.z + random.nextGaussian() * 0.2,
                    random.nextGaussian() * 0.12, random.nextGaussian() * 0.12, random.nextGaussian() * 0.12);
        }
        for (int i = 0; i < count; i++) {
            mc.particleEngine.createParticle(ParticleTypes.BUBBLE, hit.x + random.nextGaussian() * 0.1,
                    hit.y + random.nextGaussian() * 0.1, hit.z + random.nextGaussian() * 0.1,
                    random.nextGaussian() * 0.04, random.nextGaussian() * 0.04, random.nextGaussian() * 0.04);
        }
    }

    public static void spawnSparks(ParticleEngine engine, RandomSource random, Vec3 hit, Vec3 normal, int count) {
        Vec3 origin = hit.add(normal.scale(0.035));
        int sparks = Math.min(count * 2, 64);
        for (int i = 0; i < sparks; i++) {
            double speed = 0.09 + random.nextDouble() * 0.16;
            engine.createParticle(ModParticles.METAL_SPARK.get(), origin.x, origin.y, origin.z,
                    normal.x * speed + random.nextGaussian() * 0.075,
                    normal.y * speed + random.nextGaussian() * 0.075 + 0.035,
                    normal.z * speed + random.nextGaussian() * 0.075);
        }
    }

    public static void spawnDistantBurst(ClientLevel level, BlockPos pos, Vec3 hit, Vec3 normal) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !TaczExtrasConfig.CLIENT.showDistantImpacts.get()
                || !TaczExtrasConfig.COMMON.enableBulletImpactPatch.get()
                || !TaczExtrasConfig.COMMON.enableBulletHitParticles.get() || !RenderConfig.HIT_PARTICLE_ENABLE.get()
                || mc.options.particles().get() == ParticleStatus.MINIMAL) return;

        double distanceSquared = mc.player.distanceToSqr(hit);
        if (distanceSquared <= MIN_DISTANT_BURST * MIN_DISTANT_BURST
                || distanceSquared > TracerSegments.MAX_RANGE * TracerSegments.MAX_RANGE
                || !level.hasChunkAt(BlockPos.containing(hit.add(normal.scale(0.025))))) return;

        int count = Math.min(5, TaczExtrasConfig.COMMON.bulletHitParticleCount.get());
        if (count == 0 || !acceptDistantBurst(level.getGameTime())) return;

        BlockState state = level.getBlockState(pos);
        boolean metal = isMetal(material(state));
        int tint = state.getMapColor(level, pos).col;
        float brightness = ((((tint >> 16) & 255) * 0.21f) + (((tint >> 8) & 255) * 0.72f)
                + ((tint & 255) * 0.07f)) / 255;
        float dust = brightness > 0.56f ? 0.45f : 0.84f;
        float scale = (float) Mth.clamp(Math.sqrt(distanceSquared) / 85, 1.1, 4.5);
        float dustScale = Math.min(scale, MAX_DUST_SCALE);
        Vec3 origin = hit.add(normal.scale(0.025));
        RandomSource random = level.random;
        for (int i = 0; i < count; i++) {
            Vec3 spread = new Vec3(random.nextGaussian() * 0.05, random.nextDouble() * 0.075,
                    random.nextGaussian() * 0.05);
            Vec3 velocity = normal.scale(0.12 + random.nextDouble() * 0.07).add(spread);
            if (!metal) {
                ImpactDustParticle.spawn(mc, level, origin, velocity, dustScale, dust);
                continue;
            }
            Particle particle = mc.particleEngine.createParticle(ModParticles.METAL_SPARK.get(), origin.x, origin.y, origin.z,
                    velocity.x, velocity.y, velocity.z);
            if (particle == null) continue;
            particle.setParticleSpeed(velocity.x, velocity.y, velocity.z);
            particle.scale(scale * 1.8f);
            particle.setLifetime(9);
        }
    }

    private static boolean acceptDistantBurst(long tick) {
        if (distantBurstTick != tick) {
            distantBurstTick = tick;
            distantBursts = 0;
        }
        if (distantBursts >= MAX_DISTANT_BURSTS_PER_TICK) return false;
        distantBursts++;
        return true;
    }
}

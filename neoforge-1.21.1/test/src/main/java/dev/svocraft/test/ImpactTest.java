package dev.svocraft.test;

import com.tacz.guns.client.particle.BulletHoleParticle;
import com.tacz.guns.client.particle.HitBlockEffectHandler;
import dev.svocraft.test.mixin.ParticleQueueAccessor;
import io.github.thefakedevs.taczextras.client.particle.MetalSparkParticle;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.BubbleParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SplashParticle;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

/** Calls TaCZ's packet handler downstream of deserialization on a live client. */
public final class ImpactTest {
    private static List<SoundEvent> capture;

    public static boolean record(SoundEvent event, float volume, float pitch) {
        if (capture == null) return false;
        capture.add(event);
        check(volume > 0 && volume <= 1.001f && pitch >= 0.8f && pitch <= 1.201f,
                "Invalid volume or pitch for " + event.getLocation() + ": " + volume + ", " + pitch);
        return true;
    }

    public static void tick(Minecraft client, int tick) {
        if (tick != 55) return;

        samples(client, ModSounds.BULLET_HIT_GENERIC.get(), 16);
        samples(client, ModSounds.BULLET_HIT_METAL.get(), 5);
        samples(client, ModSounds.BULLET_HIT_WATER.get(), 6);

        ClientLevel level = client.level;
        BlockPos pos = client.player.blockPosition().above(3);
        check(level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above()), "Impact test requires empty air above spawn");
        var original = level.getBlockState(pos);
        var above = level.getBlockState(pos.above());
        var patch = TaczExtrasConfig.COMMON.enableBulletImpactPatch;
        boolean enabled = patch.get();
        try {
            var stone = hit(client, pos, Blocks.STONE, "9mm",
                    SoundType.STONE.getHitSound(), ModSounds.BULLET_HIT_GENERIC.get());
            expect(stone, TerrainParticle.class, 4);
            expect(stone, MetalSparkParticle.class, 0);
            expect(stone, BulletHoleParticle.class, 1);

            // The same material in the same tick should not replay its sounds.
            var pellet = hit(client, pos, Blocks.STONE, "12g");
            expect(pellet, TerrainParticle.class, 1);

            var metal = hit(client, pos, Blocks.IRON_BLOCK, "9mm",
                    SoundType.METAL.getHitSound(), ModSounds.BULLET_HIT_METAL.get());
            expect(metal, TerrainParticle.class, 0);
            expect(metal, MetalSparkParticle.class, 8);
            expect(metal, BulletHoleParticle.class, 1);
            Particle spark = metal.stream().filter(MetalSparkParticle.class::isInstance).findFirst().orElseThrow();
            check(spark.getLifetime() >= 9 && spark.getLifetime() <= 15, "Invalid spark lifetime");
            for (int i = 0; i < 8; i++) spark.tick();
            check(spark.isAlive(), "Spark disappeared early");
            for (int i = 8; i < 16; i++) spark.tick();
            check(!spark.isAlive(), "Expired spark remained alive");

            var water = hit(client, pos, Blocks.WATER, "9mm", ModSounds.BULLET_HIT_WATER.get());
            expect(water, SplashParticle.class, 8);
            expect(water, BubbleParticle.class, 4);
            expect(water, BulletHoleParticle.class, 0);
            expect(water, TerrainParticle.class, 0);
            expect(water, MetalSparkParticle.class, 0);

            level.setBlock(pos.above(), Blocks.WATER.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE);
            var submerged = hit(client, pos, Blocks.IRON_BLOCK, "9mm");
            expect(submerged, SplashParticle.class, 8);
            expect(submerged, BubbleParticle.class, 4);
            expect(submerged, BulletHoleParticle.class, 0);
            expect(submerged, MetalSparkParticle.class, 0);

            level.setBlock(pos.above(), above, Block.UPDATE_KNOWN_SHAPE);
            patch.set(false);
            var nativeHit = hit(client, pos, Blocks.OAK_PLANKS, "9mm", SoundType.WOOD.getStepSound());
            expect(nativeHit, TerrainParticle.class, 3);
            expect(nativeHit, BulletHoleParticle.class, 1);
        } finally {
            patch.set(enabled);
            level.setBlock(pos.above(), above, Block.UPDATE_KNOWN_SHAPE);
            level.setBlock(pos, original, Block.UPDATE_KNOWN_SHAPE);
        }
        System.out.println("EXTRAS PASS impacts");
    }

    private static List<Particle> hit(Minecraft client, BlockPos pos, Block material, String ammo,
                                      SoundEvent... sounds) {
        ClientLevel level = client.level;
        level.setBlock(pos, material.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE);
        check(level.getBlockState(pos).is(material), "Failed to set test surface " + material);
        Queue<Particle> queue = ((ParticleQueueAccessor) (Object) client.particleEngine).svoTest$pendingParticles();
        int before = queue.size();
        capture = new ArrayList<>();
        try {
            HitBlockEffectHandler.handle(level, Vec3.atBottomCenterOf(pos.above()), Direction.UP, pos,
                    "tacz:" + ammo, "tacz:glock_17", "tacz:glock_17_display", false);
            check(capture.equals(List.of(sounds)), "Unexpected sounds for " + material
                    + " on " + ammo + " " + capture + ", expected " + List.of(sounds));
            return queue.stream().skip(before).toList();
        } finally {
            capture = null;
        }
    }

    private static void samples(Minecraft client, SoundEvent sound, int count) {
        var pool = client.getSoundManager().getSoundEvent(sound.getLocation());
        check(pool != null && pool.getWeight() == count, "Missing sounds for " + sound.getLocation());
    }

    private static void expect(List<Particle> particles, Class<? extends Particle> type, int expected) {
        long count = particles.stream().filter(type::isInstance).count();
        check(count == expected, type.getSimpleName() + " count " + count + ", expected " + expected);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}

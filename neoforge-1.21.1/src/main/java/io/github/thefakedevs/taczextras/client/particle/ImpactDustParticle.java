package io.github.thefakedevs.taczextras.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.particles.ParticleGroup;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

public final class ImpactDustParticle extends TextureSheetParticle {
    private static final Optional<ParticleGroup> DUST_GROUP = Optional.of(new ParticleGroup(240));
    private float initialAlpha = 0.80f;
    private static final ResourceLocation[] SPRITES = {
            ResourceLocation.withDefaultNamespace("big_smoke_3"),
            ResourceLocation.withDefaultNamespace("big_smoke_5"),
            ResourceLocation.withDefaultNamespace("big_smoke_6"),
            ResourceLocation.withDefaultNamespace("big_smoke_8")
    };

    private ImpactDustParticle(ClientLevel level, Vec3 origin, Vec3 velocity, TextureAtlas atlas, float scale, float tint) {
        super(level, origin.x, origin.y, origin.z);
        setParticleSpeed(velocity.x, velocity.y, velocity.z);
        lifetime = 24 + random.nextInt(5);
        gravity = -0.02f;
        friction = 0.88f;
        hasPhysics = true;
        quadSize = scale * (0.38f + random.nextFloat() * 0.13f);
        roll = oRoll = random.nextFloat() * Mth.TWO_PI;
        setSize(0.06f, 0.06f);
        setColor(tint, tint * 0.96f, tint * 0.88f);
        setSprite(atlas.getSprite(SPRITES[random.nextInt(SPRITES.length)]));
    }

    private float progress(float partialTick) {
        return Mth.clamp((age + partialTick) / lifetime, 0, 1);
    }

    @Override public float getQuadSize(float partialTick) {
        float progress = progress(partialTick);
        float spread = 1 - (1 - progress) * (1 - progress);
        return quadSize * Mth.lerp(spread, 0.58f, 1.55f);
    }

    @Override public void render(VertexConsumer consumer, Camera camera, float partialTick) {
        float fade = Mth.clamp((progress(partialTick) - 0.14f) / 0.86f, 0, 1);
        setAlpha(initialAlpha * (1 - fade) * (1 - fade));
        super.render(consumer, camera, partialTick);
    }

    @Override public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override public Optional<ParticleGroup> getParticleGroup() {
        return DUST_GROUP;
    }

    public static void spawn(Minecraft client, ClientLevel level, Vec3 origin, Vec3 velocity, float scale, float tint) {
        if (client.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES) instanceof TextureAtlas atlas) {
            client.particleEngine.add(new ImpactDustParticle(level, origin, velocity, atlas, scale, tint));
        }
    }

    public static void spawnMuzzleSmoke(Minecraft client, Vec3 origin, Vec3 velocity) {
        if (client.level != null
                && client.getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES) instanceof TextureAtlas atlas) {
            var puff = new ImpactDustParticle(client.level, origin, velocity, atlas, .18f, .84f);
            puff.initialAlpha = .32f;
            puff.lifetime = 8;
            puff.hasPhysics = false;
            client.particleEngine.add(puff);
        }
    }
}

package io.github.thefakedevs.taczextras.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import io.github.thefakedevs.taczextras.TaczExtras;
import io.github.thefakedevs.taczextras.client.particle.MetalSparkParticle;
import io.github.thefakedevs.taczextras.registry.ModParticles;

@EventBusSubscriber(modid = TaczExtras.MOD_ID, value = Dist.CLIENT)
public final class ClientModEvents {
    private ClientModEvents() {
    }

    @SubscribeEvent
    public static void registerParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.METAL_SPARK.get(), MetalSparkParticle.Provider::new);
    }
}

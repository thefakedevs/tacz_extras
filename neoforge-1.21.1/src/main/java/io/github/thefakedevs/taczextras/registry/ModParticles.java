package io.github.thefakedevs.taczextras.registry;

import io.github.thefakedevs.taczextras.TaczExtras;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class ModParticles {
    private static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, TaczExtras.MOD_ID);

    public static final Supplier<SimpleParticleType> METAL_SPARK =
            PARTICLES.register("metal_spark", () -> new SimpleParticleType(false) {});

    private ModParticles() {}

    public static void register(IEventBus eventBus) {
        PARTICLES.register(eventBus);
    }
}

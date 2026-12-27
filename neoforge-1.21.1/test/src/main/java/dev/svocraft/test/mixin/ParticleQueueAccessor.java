package dev.svocraft.test.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Queue;

@Mixin(ParticleEngine.class)
public interface ParticleQueueAccessor {
    @Accessor("particlesToAdd")
    Queue<Particle> svoTest$pendingParticles();
}

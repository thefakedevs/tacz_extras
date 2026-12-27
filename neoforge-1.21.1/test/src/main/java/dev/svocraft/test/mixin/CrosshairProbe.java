package dev.svocraft.test.mixin;

import com.tacz.guns.client.event.RenderCrosshairEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = RenderCrosshairEvent.class, remap = false)
public interface CrosshairProbe {
    @Accessor("hitTimestamp") static long hit() { throw new AssertionError(); }
    @Accessor("killTimestamp") static long kill() { throw new AssertionError(); }
    @Accessor("headShotTimestamp") static long head() { throw new AssertionError(); }
}

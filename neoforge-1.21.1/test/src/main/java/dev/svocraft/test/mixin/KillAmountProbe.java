package dev.svocraft.test.mixin;

import com.tacz.guns.client.gui.overlay.KillAmountOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = KillAmountOverlay.class, remap = false)
public interface KillAmountProbe {
    @Accessor("killAmount") static int count() { throw new AssertionError(); }
    @Accessor("killTimestamp") static long timestamp() { throw new AssertionError(); }
}

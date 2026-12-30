package dev.svocraft.test.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MouseHandler.class)
public interface MouseGrabAccessor {
    @Accessor("mouseGrabbed")
    void svoTest$setMouseGrabbed(boolean grabbed);
}

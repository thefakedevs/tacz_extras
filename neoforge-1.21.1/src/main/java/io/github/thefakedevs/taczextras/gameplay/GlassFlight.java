package io.github.thefakedevs.taczextras.gameplay;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/** Per-projectile hooks, shared only by the TaCZ collision mixins. */
public interface GlassFlight {
    void taczExtras$shattered(BlockPos pos);
    boolean taczExtras$alreadyHit(Entity target);
}

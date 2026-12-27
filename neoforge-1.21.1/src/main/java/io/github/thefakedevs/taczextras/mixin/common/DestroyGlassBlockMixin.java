package io.github.thefakedevs.taczextras.mixin.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.tacz.guns.api.event.server.AmmoHitBlockEvent;
import com.tacz.guns.event.ammo.DestroyGlassBlock;
import io.github.thefakedevs.taczextras.gameplay.GlassFlight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = DestroyGlassBlock.class, remap = false)
abstract class DestroyGlassBlockMixin {
    // TaCZ has already checked its own material list, hardness and DestroyGlass setting.
    @WrapOperation(method = "onAmmoHitBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;)Z"))
    private static boolean taczExtras$shatter(Level level, BlockPos pos, boolean drops, Entity owner,
                                             Operation<Boolean> original, @Local(argsOnly = true) AmmoHitBlockEvent hit) {
        var state = hit.getState();
        if (!state.is(Blocks.GLASS) && !state.is(Blocks.GLASS_PANE) && !state.is(Blocks.TINTED_GLASS)
                && !(state.getBlock() instanceof StainedGlassBlock)
                && !(state.getBlock() instanceof StainedGlassPaneBlock)) {
            return original.call(level, pos, drops, owner);
        }
        // Level.destroyBlock alone bypasses block protection (including SVO safezones).
        if (owner instanceof ServerPlayer player && (!level.mayInteract(player, pos)
                || NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, state, player)).isCanceled())) {
            return false;
        }
        if (level.getBlockState(pos) != state) return false;
        boolean broken = original.call(level, pos, drops, owner);
        if (broken && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
            ((GlassFlight) hit.getAmmo()).taczExtras$shattered(pos);
        }
        return broken;
    }
}

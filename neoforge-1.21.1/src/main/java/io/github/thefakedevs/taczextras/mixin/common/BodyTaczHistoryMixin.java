package io.github.thefakedevs.taczextras.mixin.common;

import com.tacz.guns.util.HitboxHelper;
import com.tacz.guns.config.common.OtherConfig;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.thefakedevs.taczextras.gameplay.body.BodyTrace;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.LinkedList;
import java.util.WeakHashMap;

@Mixin(value = HitboxHelper.class, remap = false)
abstract class BodyTaczHistoryMixin {
    @Shadow @Final private static WeakHashMap<Player, LinkedList<AABB>> PLAYER_HITBOXES;

    // PlayerRevive Compat recreates both boxes of a downed player. Keep its corrected
    // position but recover the pose from the same historical tick, when available.
    @WrapMethod(method = "getFixedBoundingBox")
    private static AABB taczExtras$preservePose(Entity target, Entity owner, Operation<AABB> original) {
        AABB corrected = original.call(target, owner);
        if (!(target instanceof ServerPlayer player) || !(owner instanceof ServerPlayer shooter)
                || BodyTrace.hasSnapshot(corrected) || corrected.getYsize() > player.getScale()
                || !OtherConfig.SERVER_HITBOX_LATENCY_FIX.get()) return corrected;
        var saved = PLAYER_HITBOXES.get(player);
        if (saved == null || saved.isEmpty()) return corrected;
        int ticks = Mth.floor(shooter.connection.latency() / 1000.0 * 20.0 + .5);
        return BodyTrace.restore(corrected, saved.get(Mth.clamp(ticks, 0, saved.size() - 1)));
    }

    @ModifyExpressionValue(method = "onPlayerTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private static AABB taczExtras$savePose(AABB box, Player player) {
        return BodyTrace.remember(box, player);
    }
}

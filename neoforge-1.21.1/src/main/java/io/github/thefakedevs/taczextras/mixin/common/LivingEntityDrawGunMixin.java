package io.github.thefakedevs.taczextras.mixin.common;

import com.tacz.guns.entity.shooter.LivingEntityDrawGun;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import io.github.thefakedevs.taczextras.gameplay.BoltMemory;
import io.github.thefakedevs.taczextras.gameplay.BoltStateAccess;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LivingEntityDrawGun.class, remap = false)
public abstract class LivingEntityDrawGunMixin {
    @Shadow @Final private ShooterDataHolder data;
    @Shadow @Final private LivingEntity shooter;

    @Redirect(method = "draw", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/entity/shooter/ShooterDataHolder;initialData()V"))
    private void taczExtras$saveOnDraw(ShooterDataHolder holder) {
        BoltStateAccess access = (BoltStateAccess) holder;
        BoltMemory memory = access.taczExtras$getBolts();
        if (memory == null || holder.gunScriptFailed || !BoltMemory.enabled()) {
            holder.initialData();
            return;
        }
        memory.suspend(holder);
        holder.initialData();
        access.taczExtras$setBolts(memory);
    }

    @Inject(method = "draw", at = @At("TAIL"))
    private void taczExtras$restoreOnDraw(CallbackInfo ci) {
        BoltMemory memory = ((BoltStateAccess) data).taczExtras$getBolts();
        if (memory != null && shooter instanceof Player owner) {
            memory.resume(data, owner);
        }
    }
}

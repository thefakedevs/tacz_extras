package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.gameplay.LocalPlayerBolt;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LocalPlayerBolt.class, remap = false)
public abstract class LocalPlayerBoltMixin {
    @Shadow @Final private LocalPlayerDataHolder data;
    @Shadow @Final private LocalPlayer player;
    @Unique private boolean taczExtras$silentRetry;

    @Inject(method = "bolt", at = @At("HEAD"))
    private void taczExtras$retryDesynchronizedBolt(CallbackInfo ci) {
        taczExtras$silentRetry = false;
        if (!data.isBolting || data.clientStateLock || data.isCharging
                || !TaczExtrasConfig.COMMON.enableEnhancedBolting.get()
                || IGunOperator.fromLivingEntity(player).getSynIsBolting()) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (stack.getItem() instanceof IGun gun && !gun.hasBulletInBarrel(stack)) {
            // The original method still validates ammo, action type and display, then locks and sends.
            data.isBolting = false;
            taczExtras$silentRetry = true;
        }
    }

    @Inject(method = "lambda$bolt$0", cancellable = true, at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/client/resource/GunDisplayInstance;getAnimationStateMachine()Lcom/tacz/guns/api/client/animation/statemachine/LuaAnimationStateMachine;"))
    private void taczExtras$skipDuplicateFeedback(CallbackInfo ci) {
        if (taczExtras$silentRetry) {
            ci.cancel();
        }
    }
}

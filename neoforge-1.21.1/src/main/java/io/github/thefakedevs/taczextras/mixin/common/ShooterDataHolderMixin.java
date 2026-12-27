package io.github.thefakedevs.taczextras.mixin.common;

import com.tacz.guns.entity.shooter.ShooterDataHolder;
import io.github.thefakedevs.taczextras.gameplay.BoltMemory;
import io.github.thefakedevs.taczextras.gameplay.BoltStateAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ShooterDataHolder.class, remap = false)
public abstract class ShooterDataHolderMixin implements BoltStateAccess {
    @Unique private BoltMemory taczExtras$bolts;

    @Override public BoltMemory taczExtras$getBolts() {
        return taczExtras$bolts;
    }

    @Override public void taczExtras$setBolts(BoltMemory memory) {
        taczExtras$bolts = memory;
    }

    @Inject(method = "initialData", at = @At("HEAD"))
    private void taczExtras$reset(CallbackInfo ci) {
        taczExtras$bolts = null;
    }

    // GunScriptGuard may observe the hotbar change before the draw packet arrives.
    @Inject(method = "cancelGunScriptState", at = @At("HEAD"))
    private void taczExtras$beforeCancel(CallbackInfo ci) {
        if (taczExtras$bolts != null) {
            taczExtras$bolts.suspend((ShooterDataHolder) (Object) this);
        }
    }
}

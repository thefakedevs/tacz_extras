package io.github.thefakedevs.taczextras.mixin.common;

import com.tacz.guns.entity.shooter.LivingEntityBolt;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LivingEntityBolt.class, remap = false)
public abstract class LivingEntityBoltMixin {
    @Shadow @Final private ShooterDataHolder data;
    @Shadow @Final private LivingEntity shooter;

    // Keep TaCZ's native ammo/cooldown checks, GunTime clock, Lua start and forced ADS exit.
    @Inject(method = "bolt", at = @At("RETURN"))
    private void taczExtras$trackBolt(CallbackInfo ci) {
        if (!data.isBolting || !(shooter instanceof Player) || !BoltMemory.enabled()) {
            return;
        }
        BoltStateAccess access = (BoltStateAccess) data;
        BoltMemory memory = access.taczExtras$getBolts();
        if (memory == null) {
            memory = new BoltMemory();
            access.taczExtras$setBolts(memory);
        }
        if (data.currentGunItem != null && data.currentGunItem.get() == shooter.getMainHandItem()) {
            memory.start(shooter.getMainHandItem());
        }
    }

    @Inject(method = "tickBolt", at = @At("HEAD"))
    private void taczExtras$checkStack(CallbackInfo ci) {
        BoltMemory memory = ((BoltStateAccess) data).taczExtras$getBolts();
        if (data.isBolting && memory != null && memory.changed(shooter.getMainHandItem())) {
            // Different instance of the same model can pass TaCZ's gun-ID check.
            memory.suspend(data);
            data.isBolting = false;
            data.boltTimestamp = -1;
            data.scriptData = null;
        }
    }

    @Inject(method = "tickBolt", at = @At("RETURN"))
    private void taczExtras$completeBolt(CallbackInfo ci) {
        BoltMemory memory = ((BoltStateAccess) data).taczExtras$getBolts();
        if (memory != null && !data.isBolting) {
            memory.finish();
        }
    }
}

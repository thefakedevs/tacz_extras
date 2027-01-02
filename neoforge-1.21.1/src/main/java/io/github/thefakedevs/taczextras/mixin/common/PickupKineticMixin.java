package io.github.thefakedevs.taczextras.mixin.common;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.TacHitResult;
import io.github.thefakedevs.taczextras.gameplay.PickupPassengerCover;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashSet;
import java.util.Set;

@Mixin(value = EntityKineticBullet.class, remap = false)
abstract class PickupKineticMixin implements PickupPassengerCover.Flight {
    @Unique private Set<VehicleEntity> taczExtras$hitPickups;

    // A penetrating round may cross several separate panels in different ticks. The hull is one target.
    @Inject(method = "onHitEntity", at = @At("HEAD"))
    private void taczExtras$rememberPickup(TacHitResult hit, Vec3 start, Vec3 end, CallbackInfo ci) {
        if (!(hit.getEntity() instanceof VehicleEntity vehicle) || !PickupPassengerCover.isPickup(vehicle)) return;
        if (taczExtras$hitPickups == null) taczExtras$hitPickups = new HashSet<>();
        taczExtras$hitPickups.add(vehicle);
    }

    @Override public boolean taczExtras$hasHitPickup(VehicleEntity vehicle) {
        return taczExtras$hitPickups != null && taczExtras$hitPickups.contains(vehicle);
    }
}

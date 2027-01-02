package io.github.thefakedevs.taczextras.gameplay;

import com.atsuishio.superbwarfare.entity.vehicle.SodayoPickUpEntity;
import com.atsuishio.superbwarfare.entity.vehicle.SodayoPickUpHmgEntity;
import com.atsuishio.superbwarfare.entity.vehicle.SodayoPickUpTowEntity;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.OBB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

public final class PickupPassengerCover {
    private PickupPassengerCover() {}

    public static boolean isPickup(VehicleEntity vehicle) {
        return vehicle instanceof SodayoPickUpEntity || vehicle instanceof SodayoPickUpHmgEntity
                || vehicle instanceof SodayoPickUpTowEntity;
    }

    public static boolean hasExposedPassengers(VehicleEntity vehicle) {
        return isPickup(vehicle) && vehicle.getPassengers().stream().anyMatch(passenger ->
                passenger.isAlive() && passenger.isPickable() && !passenger.isSpectator() && !vehicle.isEnclosed(passenger));
    }

    public interface Flight {
        boolean taczExtras$hasHitPickup(VehicleEntity vehicle);
    }

    public static Optional<Vec3> clip(List<OBB> parts, Optional<Vec3> broadHit, Vec3 start, Vec3 end) {
        if (parts.isEmpty()) return broadHit;
        Vec3 nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        var from = OBB.vec3ToVector3d(start);
        var to = OBB.vec3ToVector3d(end);
        for (OBB part : parts) {
            // SBW's ordinary bullets also skip the movement-only collision box.
            if (part.part == OBB.Part.COLLISION) continue;
            if (part.contains(start)) return Optional.of(start);
            var intersection = part.clip(from, to);
            if (intersection.isEmpty()) continue;
            Vec3 point = OBB.vector3dToVec3(intersection.get());
            double distance = start.distanceToSqr(point);
            if (distance < nearestDistance) {
                nearest = point;
                nearestDistance = distance;
            }
        }
        return Optional.ofNullable(nearest);
    }
}

import com.atsuishio.superbwarfare.tools.OBB;
import io.github.thefakedevs.taczextras.gameplay.PickupPassengerCover;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class PickupCoverTest {
    private static int checks;

    private static OBB part(OBB.Part kind, Vector3d center, Vector3d extents, Quaterniond rotation) {
        return new OBB(rotation.transform(center), extents, rotation, kind);
    }

    private static Vec3 rotate(Vec3 point, Quaterniond rotation) {
        return OBB.vector3dToVec3(rotation.transform(OBB.vec3ToVector3d(point)));
    }

    private static void ray(List<OBB> parts, AABB bounds, Quaterniond rotation, Vec3 start, Vec3 rider, Vec3 end,
                            Vec3 expected, String description) {
        start = rotate(start, rotation);
        rider = rotate(rider, rotation);
        end = rotate(end, rotation);
        Optional<Vec3> broad = bounds.clip(start, end);
        if (broad.isEmpty() || start.distanceToSqr(broad.get()) > start.distanceToSqr(rider)) {
            throw new AssertionError(description + " missing original vehicle occlusion");
        }
        Optional<Vec3> actual = PickupPassengerCover.clip(parts, broad, start, end);
        Vec3 wanted = expected == null ? null : rotate(expected, rotation);
        if ((wanted == null) != actual.isEmpty()
                || (wanted != null && actual.get().distanceTo(wanted) > 1e-6)) {
            throw new AssertionError(description + " expected=" + wanted + " actual=" + actual);
        }
        checks++;
    }

    private static void checkRotation(double angle) {
        Quaterniond rotation = new Quaterniond().rotationY(angle);
        // Same rear body and cabin panels as the stock sodayo_pick_up data.
        List<OBB> parts = List.of(
                part(OBB.Part.COLLISION, new Vector3d(0, .719, .563), new Vector3d(1.25, .729, 3.375), rotation),
                part(OBB.Part.EMPTY, new Vector3d(0, 1, .593), new Vector3d(1.1875, .5, 3.41), rotation),
                part(OBB.Part.EMPTY, new Vector3d(0, 1.875, .375), new Vector3d(1.1875, .375, .1875), rotation),
                part(OBB.Part.EMPTY, new Vector3d(0, 2.15625, .9), new Vector3d(1.1875, .094, .34375), rotation));
        AABB bounds = parts.stream().map(OBB::getWorldAABB).reduce(AABB::minmax).orElseThrow();
        ray(parts, bounds, rotation, new Vec3(8, 1.9, -.7), new Vec3(1.05, 1.9, -.7),
                new Vec3(-8, 1.9, -.7), null, "side rider");
        ray(parts, bounds, rotation, new Vec3(-8, 1.9, -.7), new Vec3(-1.05, 1.9, -.7),
                new Vec3(8, 1.9, -.7), null, "opposite side rider");
        ray(parts, bounds, rotation, new Vec3(0, 1.9, -8), new Vec3(0, 1.9, -2.75),
                new Vec3(0, 1.9, 8), new Vec3(0, 1.9, .1875), "rear rider then cabin panel");

        // A ray from the front crosses the cabin's back panel before the open rider.
        Vec3 start = rotate(new Vec3(0, 1.9, 8), rotation);
        Vec3 rider = rotate(new Vec3(0, 1.9, -2.75), rotation);
        Vec3 end = rotate(new Vec3(0, 1.9, -8), rotation);
        Optional<Vec3> broad = bounds.clip(start, end);
        Vec3 cabin = rotate(new Vec3(0, 1.9, .5625), rotation);
        if (broad.isEmpty() || PickupPassengerCover.clip(parts, broad, start, end).orElseThrow().distanceTo(cabin) > 1e-6)
            throw new AssertionError("cabin cover must remain at yaw " + angle + ", broad=" + broad);
        checks++;

        start = rotate(new Vec3(8, 1.25, -.7), rotation);
        rider = rotate(new Vec3(.8, 1.25, -.7), rotation);
        end = rotate(new Vec3(-8, 1.25, -.7), rotation);
        broad = bounds.clip(start, end);
        Vec3 body = rotate(new Vec3(1.1875, 1.25, -.7), rotation);
        if (broad.isEmpty() || PickupPassengerCover.clip(parts, broad, start, end).orElseThrow().distanceTo(body) > 1e-6)
            throw new AssertionError("lower body cover must remain at yaw " + angle);
        if (!PickupPassengerCover.clip(List.of(), broad, start, end).equals(broad))
            throw new AssertionError("unavailable vehicle parts must retain the original hit");
        checks += 2;

        Vec3 gap = rotate(new Vec3(0, 1.9, -1), rotation);
        end = rotate(new Vec3(0, 1.9, 3), rotation);
        if (PickupPassengerCover.clip(parts, Optional.empty(), gap, end).orElseThrow()
                .distanceTo(rotate(new Vec3(0, 1.9, .1875), rotation)) > 1e-6)
            throw new AssertionError("a segment starting inside the empty AABB must still hit the cabin");
        start = rotate(new Vec3(0, 1.9, .375), rotation);
        if (!PickupPassengerCover.clip(parts, Optional.empty(), start, end).orElseThrow().equals(start))
            throw new AssertionError("a new projectile starting inside a panel must be intercepted");
        checks += 2;

        // Reverse part order to exercise the nearest physical hit behind an exposed rider.
        List<OBB> reversed = new ArrayList<>(parts);
        java.util.Collections.reverse(reversed);
        ray(reversed, bounds, rotation, new Vec3(0, 1.9, -8), new Vec3(0, 1.9, -2.75),
                new Vec3(0, 1.9, 8), new Vec3(0, 1.9, .1875), "order-independent rear hit");
    }

    public static void main(String[] args) {
        for (double angle : new double[]{0, Math.PI / 4, Math.PI / 2, Math.PI}) checkRotation(angle);
        System.out.println("PICKUP COVER PASS " + checks);
    }
}

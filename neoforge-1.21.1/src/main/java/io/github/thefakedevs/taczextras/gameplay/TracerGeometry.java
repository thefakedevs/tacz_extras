package io.github.thefakedevs.taczextras.gameplay;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

public final class TracerGeometry {
    private TracerGeometry() {}

    public record Span(Vec3 start, Vec3 end) {}

    public static double distanceSquared(Vec3 point, Vec3 start, Vec3 end) {
        Vec3 delta = end.subtract(start);
        double lengthSquared = delta.lengthSqr();
        if (lengthSquared == 0) return point.distanceToSqr(start);
        double t = Mth.clamp(point.subtract(start).dot(delta) / lengthSquared, 0, 1);
        return point.distanceToSqr(start.add(delta.scale(t)));
    }

    public static Span clipToRange(Vec3 start, Vec3 end, Vec3 center, double range) {
        Vec3 direction = end.subtract(start);
        double lengthSquared = direction.lengthSqr();
        if (lengthSquared < 1.0e-12) return null;
        Vec3 offset = center.subtract(start);
        double middle = offset.dot(direction) / lengthSquared;
        double remaining = range * range - offset.subtract(direction.scale(middle)).lengthSqr();
        if (remaining <= 0) return null;
        double extent = Math.sqrt(remaining / lengthSquared);
        double first = Math.max(0, middle - extent);
        double last = Math.min(1, middle + extent);
        if (first >= last) return null;
        return new Span(first == 0 ? start : start.lerp(end, first), last == 1 ? end : start.lerp(end, last));
    }

    // Sample inside each grid interval, including negative coordinates and crossings at chunk corners.
    public static List<Span> loadedSpans(Span span, Predicate<BlockPos> isLoaded) {
        Vec3 start = span.start();
        Vec3 end = span.end();
        double dx = end.x - start.x;
        double dz = end.z - start.z;
        double nextX = firstBoundary(start.x, dx);
        double nextZ = firstBoundary(start.z, dz);
        double stepX = 16 / Math.abs(dx);
        double stepZ = 16 / Math.abs(dz);
        List<Span> visible = new ArrayList<>();
        double runStart = -1;
        for (double from = 0; from < 1; ) {
            double to = Math.min(1, Math.min(nextX, nextZ));
            if (isLoaded.test(BlockPos.containing(start.lerp(end, (from + to) * 0.5)))) {
                if (runStart < 0) runStart = from;
            } else if (runStart >= 0) {
                visible.add(new Span(start.lerp(end, runStart), start.lerp(end, from)));
                runStart = -1;
            }
            if (nextX <= to + 1.0e-12) nextX += stepX;
            if (nextZ <= to + 1.0e-12) nextZ += stepZ;
            from = to;
        }
        if (runStart >= 0) visible.add(new Span(start.lerp(end, runStart), end));
        return visible;
    }

    private static double firstBoundary(double start, double delta) {
        if (delta == 0) return Double.POSITIVE_INFINITY;
        double chunk = start / 16;
        double boundary = delta > 0 ? Math.floor(chunk) + 1 : Math.ceil(chunk) - 1;
        return (boundary * 16 - start) / delta;
    }
}

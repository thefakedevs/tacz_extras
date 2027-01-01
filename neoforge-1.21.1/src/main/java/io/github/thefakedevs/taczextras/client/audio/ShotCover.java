package io.github.thefakedevs.taczextras.client.audio;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;

/** Integrates the actual length inside collision boxes, including slabs and thin doors. */
public final class ShotCover implements Shapes.DoubleLineConsumer {
    private static final double MAX_SOLID = 8;
    private static final double EPS = 1e-7;
    private final BlockGetter world;
    private final CollisionContext context;
    private Vec3 start, direction;
    private double length, solid, first, last;
    private double localX, localY, localZ, enter, exit;

    private ShotCover(BlockGetter world, CollisionContext context) {
        this.world = world;
        this.context = context;
    }

    public static double sample(BlockGetter world, CollisionContext context, Vec3 listener, Vec3 muzzle) {
        ShotCover ray = new ShotCover(world, context);
        double depth = ray.trace(listener, muzzle);
        if (depth < EPS) return 0;

        // Probe paths around the obstruction, keeping both ends fixed at the actual ears and muzzle.
        // On a broad wall all paths hit. At a corner or low parapet some sound can travel around it.
        Vec3 middle = listener.add(ray.direction.scale((ray.first + ray.last) * .5));
        Vec3 side = new Vec3(ray.direction.z, 0, -ray.direction.x).normalize();
        if (side.lengthSqr() < EPS) side = new Vec3(1, 0, 0);
        Vec3 up = ray.direction.cross(side);
        double width = Math.min(1.6, ray.length * .32);
        double direct = ShotAcoustics.obstruction(depth);
        double left = ray.via(listener, middle.add(side.scale(width)), muzzle, direct);
        double right = ray.via(listener, middle.subtract(side.scale(width)), muzzle, direct);
        double top = ray.via(listener, middle.add(up.scale(width * .75)), muzzle, direct);
        double best = Math.min(left, Math.min(right, top));
        return .30 * direct + .28 * (left + right + top) / 3 + .42 * best;
    }

    private double via(Vec3 listener, Vec3 bend, Vec3 muzzle, double direct) {
        double depth = trace(listener, bend);
        if (depth < MAX_SOLID) depth += trace(bend, muzzle);
        return Math.min(direct, ShotAcoustics.obstruction(depth));
    }

    private double trace(Vec3 from, Vec3 to) {
        start = from;
        length = from.distanceTo(to);
        if (length < EPS) return 0;
        direction = to.subtract(from).scale(1 / length);
        solid = last = 0;
        first = length;
        BlockGetter.traverseBlocks(from, to, this, ShotCover::visit, ray -> Boolean.FALSE);
        return solid;
    }

    private Boolean visit(BlockPos pos) {
        var state = world.getBlockState(pos);
        if (state.isAir()) return null;
        var shape = state.getCollisionShape(world, pos, context);
        if (shape.isEmpty()) return null;
        localX = start.x - pos.getX();
        localY = start.y - pos.getY();
        localZ = start.z - pos.getZ();
        if (shape == Shapes.block()) {
            consume(0, 0, 0, 1, 1, 1);
        } else {
            shape.forAllBoxes(this);
        }
        // traverseBlocks continues only for a null result.
        return solid >= MAX_SOLID ? Boolean.TRUE : null;
    }

    @Override
    public void consume(double x0, double y0, double z0, double x1, double y1, double z1) {
        enter = 0;
        exit = length;
        if (!clip(localX, direction.x, x0, x1) || !clip(localY, direction.y, y0, y1)
                || !clip(localZ, direction.z, z0, z1)) return;
        first = Math.min(first, enter);
        last = Math.max(last, exit);
        solid = Math.min(MAX_SOLID, solid + exit - enter);
    }

    private boolean clip(double origin, double delta, double min, double max) {
        if (Math.abs(delta) < EPS) return origin >= min && origin < max;
        double a = (min - origin) / delta;
        double b = (max - origin) / delta;
        enter = Math.max(enter, Math.min(a, b));
        exit = Math.min(exit, Math.max(a, b));
        return exit - enter > EPS;
    }
}

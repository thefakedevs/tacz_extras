package dev.svocraft.test;

import io.github.thefakedevs.taczextras.client.audio.ShotCover;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Exercise real block collision shapes without placing anything in the test world. */
final class ShotCoverTest {
    private static final Vec3 LISTENER = new Vec3(.5, 65.62, .5);
    private static final Vec3 SHOOTER = LISTENER.add(10, 0, 0);

    private enum Scene implements BlockGetter {
        CLEAR, PANE, SLAB, LONE_BLOCK, CORNER, WALL, TWO_WALLS, THICK, ROOF;

        @Override public int getHeight() { return 384; }
        @Override public int getMinBuildHeight() { return -64; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            int x = pos.getX(), y = pos.getY(), z = pos.getZ();
            var stone = Blocks.STONE;
            var air = Blocks.AIR;
            return (switch (this) {
                case CLEAR -> air;
                case PANE -> x == 5 ? Blocks.GLASS_PANE : air;
                case SLAB -> x == 5 && y == 65 ? Blocks.STONE_SLAB : air;
                case LONE_BLOCK -> x == 5 && y == 65 && z == 0 ? stone : air;
                case CORNER -> x == 5 && z >= 0 ? stone : air;
                case WALL -> x == 5 ? stone : air;
                case TWO_WALLS -> x == 3 || x == 7 ? stone : air;
                case THICK -> x >= 4 && x <= 7 ? stone : air;
                case ROOF -> y == 69 ? stone : air;
            }).defaultBlockState();
        }

        double cover(Vec3 from, Vec3 to) {
            return ShotCover.sample(this, CollisionContext.empty(), from, to);
        }
    }

    static void verify() {
        double previous = 0;
        for (Scene scene : new Scene[]{Scene.PANE, Scene.LONE_BLOCK, Scene.CORNER,
                Scene.WALL, Scene.TWO_WALLS, Scene.THICK}) {
            double value = scene.cover(LISTENER, SHOOTER);
            check(value > previous && value < 1, "unexpected attenuation for " + scene);
            check(Math.abs(value - scene.cover(SHOOTER, LISTENER)) < 1e-6, "asymmetric " + scene);
            previous = value;
        }
        check(Scene.CLEAR.cover(LISTENER, SHOOTER) == 0, "clear shot");
        check(Scene.WALL.cover(LISTENER, LISTENER) == 0, "coincident positions");
        check(Scene.SLAB.cover(LISTENER, SHOOTER) == 0, "above slab");
        check(Scene.SLAB.cover(LISTENER.add(0, -.3, 0), SHOOTER.add(0, -.3, 0)) > 0, "through slab");
        double wall = Scene.WALL.cover(LISTENER, SHOOTER);
        check(Math.abs(wall - Scene.ROOF.cover(LISTENER, LISTENER.add(0, 10, 0))) < 1e-6, "vertical ray");
        check(Scene.WALL.cover(LISTENER, SHOOTER.add(0, 0, 8)) > wall, "oblique wall");
        System.out.println("EXTRAS PASS shot cover");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}

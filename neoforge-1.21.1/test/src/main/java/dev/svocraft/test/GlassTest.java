package dev.svocraft.test;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.config.common.AmmoConfig;
import com.tacz.guns.entity.EntityKineticBullet;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Real TaCZ collision paths in a disposable, offline, flat demo world only. */
final class GlassTest {
    private static final BlockPos WINDOW = new BlockPos(3, -59, 0);
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static boolean protectedPane;

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError("GLASS " + what);
    }

    private static void set(EntityKineticBullet bullet, String name, Object value) {
        try {
            var field = EntityKineticBullet.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(bullet, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static float fire(ServerPlayer p, String name, BlockState first, BlockState second,
                              double x, int pierce, boolean explode, boolean through) {
        return fire(p, "ak47", name, first, second, x, pierce, explode, through, 1);
    }

    private static float fire(ServerPlayer p, String gunId, String name, BlockState first, BlockState second,
                              double x, int pierce, boolean explode, boolean through, int ticks) {
        var world = p.serverLevel();
        var id = ResourceLocation.fromNamespaceAndPath("tacz", gunId);
        var data = TimelessAPI.getCommonGunIndex(id).orElseThrow().getGunData();
        var stack = GunItemBuilder.create().setId(id).setFireMode(data.getFireModeSet().getFirst())
                .setCount(1).setAmmoCount(30).setAmmoInBarrel(true).build(p.registryAccess());
        p.getInventory().selected = 0;
        p.getInventory().setItem(0, stack);
        var gun = IGunOperator.fromLivingEntity(p);
        gun.initialData();
        gun.draw(() -> stack);
        var b = new EntityKineticBullet(world, p, stack, data.getAmmoId(), id, id, false, data, data.getBulletData());
        b.setPos(0.5, -58.5, 0.5);
        b.setDeltaMovement(9, 0, 0);
        b.setShotDamageMultiplier(1.2f);
        if (pierce > 0) set(b, "pierce", pierce);
        if (explode) {
            set(b, "explosion", true);
            set(b, "explosionDelayCount", 100);
            set(b, "explosionRadius", 0.5f);
            set(b, "explosionDamage", 1f);
        }
        var target = EntityType.IRON_GOLEM.create(world);
        check(target != null, "target");
        target.moveTo(x, -60, .5, 0, 0);
        target.setOldPosAndRot();
        target.setNoAi(true);
        check(world.addFreshEntity(target), "spawn target");
        world.setBlock(WINDOW, first, 2);
        world.setBlock(WINDOW.east(), second, 2);
        var before = target.getHealth();
        if (name.equals("control")) {
            System.out.println("GLASS control trace " + target.getBoundingBox() + " fixed="
                    + com.tacz.guns.util.HitboxHelper.getFixedBoundingBox(target, p) + " hit="
                    + com.tacz.guns.util.EntityUtil.findEntityOnPath(b, b.position(), b.position().add(b.getDeltaMovement())));
        }
        b.tick();
        check(Math.abs(b.getX() - 9.5) < .001, name + " moved twice");
        if (ticks > 1) {
            check(b.isAlive() && target.getHealth() == before, name + " early hit");
            b.tick();
        }
        var damage = before - target.getHealth();
        System.out.println("GLASS " + name + " hpLost=" + damage + " end=" + b.getX()
                + " alive=" + b.isAlive() + " window=" + world.getBlockState(WINDOW));
        check(b.isAlive() == through, name + " discard");
        if (protectedPane || !AmmoConfig.DESTROY_GLASS.get()) check(world.getBlockState(WINDOW).equals(first), name + " destroyed");
        else if (!first.is(Blocks.STONE) && !first.isAir() && !name.equals("front"))
            check(world.getBlockState(WINDOW).getCollisionShape(world, WINDOW).isEmpty(), name + " intact");
        if (name.equals("front")) check(world.getBlockState(WINDOW).equals(first), "broke glass behind target");
        if (second.is(Blocks.STONE)) check(world.getBlockState(WINDOW.east()).is(Blocks.STONE), "wall destroyed");
        target.discard();
        b.discard();
        world.setBlock(WINDOW, AIR, 2);
        world.setBlock(WINDOW.east(), AIR, 2);
        return damage;
    }

    private static void ratio(float got, float expected) {
        check(Math.abs(got - expected) < .015, got + " != " + expected);
    }

    static void run(ServerPlayer p) {
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> {
            if (protectedPane && e.getPos().equals(WINDOW)) e.setCanceled(true);
        });
        var glass = Blocks.GLASS.defaultBlockState();
        var pane = Blocks.GLASS_PANE.defaultBlockState();
        var blue = Blocks.BLUE_STAINED_GLASS_PANE.defaultBlockState();
        var red = Blocks.RED_STAINED_GLASS.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        float base = fire(p, "control", AIR, AIR, 6, 1, false, false);
        check(base > 0, "missing control hit");
        ratio(fire(p, "pane", pane, AIR, 6, 1, false, false), base * .9f);
        ratio(fire(p, "block", glass, AIR, 6, 1, false, false), base * .9f);
        ratio(fire(p, "stained-window", blue, red, 6, 1, false, false), base * .81f);
        ratio(fire(p, "waterlogged", pane.setValue(BlockStateProperties.WATERLOGGED, true), AIR, 6, 1, false, false), base * .9f);
        ratio(fire(p, "flush", glass, AIR, 4.71, 1, false, false), base * .9f);
        ratio(fire(p, "wall", glass, stone, 6, 1, false, false), 0);
        ratio(fire(p, "front", pane, AIR, 2.1, 1, false, false), base);
        ratio(fire(p, "pierce", blue, AIR, 3.5, 2, false, true), base);
        ratio(fire(p, "outside-tick", glass, AIR, 11, 1, false, true), 0);
        ratio(fire(p, "ak47", "next-tick", glass, AIR, 11, 1, false, false, 2), base * .9f);
        // The SVD retains its native penetration count while crossing windows.
        float svd = fire(p, "svd", "svd-control", AIR, AIR, 6, 0, false, true, 1);
        check(svd > 0, "SVD control");
        ratio(fire(p, "svd", "svd-window", pane, AIR, 6, 0, false, true, 1), svd * .9f);
        ratio(fire(p, "svd", "svd-double", glass, blue, 6, 0, false, true, 1), svd * .81f);
        ratio(fire(p, "svd", "svd-wall", pane, stone, 6, 0, false, false, 1), 0);
        protectedPane = true;
        ratio(fire(p, "protection", blue, AIR, 6, 1, false, false), 0);
        protectedPane = false;
        AmmoConfig.DESTROY_GLASS.set(false);
        ratio(fire(p, "disabled-TaCZ", glass, AIR, 6, 1, false, false), 0);
        AmmoConfig.DESTROY_GLASS.set(true);
        TaczExtrasConfig.COMMON.glassPenetration.set(false);
        ratio(fire(p, "disabled-Extras", glass, AIR, 6, 1, false, false), 0);
        TaczExtrasConfig.COMMON.glassPenetration.set(true);
        TaczExtrasConfig.COMMON.glassDamageLoss.set(.25);
        ratio(fire(p, "custom", glass, pane, 6, 1, false, false), base * .5625f);
        TaczExtrasConfig.COMMON.glassDamageLoss.set(.1);
        ratio(fire(p, "explosive", glass, AIR, 7, 1, true, false), 0);
        System.out.println("GLASS DONE");
    }
}

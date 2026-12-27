package dev.svocraft.test;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

/** Optional screenshot proof. Invoked only by the local demo probe, after the collision assertions. */
final class GlassRange {
    private static final ResourceLocation SVD = ResourceLocation.parse("tacz:svd");
    private static final BlockPos PANE = new BlockPos(0, -59, 4);
    private static IronGolem target;
    private static volatile int stage;
    private static int fired;

    static void register() {
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post event) -> {
            var mc = Minecraft.getInstance();
            if ((stage != 1 && stage != 3) || !mc.isDemo() || !mc.hasSingleplayerServer()
                    || mc.screen != null || mc.getOverlay() != null) return;
            try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(Path.of(stage == 1 ? "svd-before.png" : "svd-after.png"));
            } catch (IOException e) {
                throw new AssertionError(e);
            }
            stage++;
        });
    }

    static void client(Minecraft mc) {
        mc.getToasts().clear();
        mc.gui.getChat().clearMessages(false);
        if (!mc.isWindowActive()) mc.setWindowActive(true);
        if (stage == 4) mc.stop();
    }

    private static void label() {
        target.setCustomName(Component.literal(String.format(Locale.ROOT, "Мишень   %.2f HP", target.getHealth())));
        target.setCustomNameVisible(true);
    }

    static void server(ServerPlayer p, int tick) {
        var world = p.serverLevel();
        if (tick == 30) {
            world.setDayTime(6000);
            world.setWeatherParameters(12000, 0, false, false);
            p.connection.teleport(.5, -60, .5, 0, 0);
            for (int x = -6; x <= 6; x++) for (int z = -2; z <= 11; z++) {
                world.setBlock(new BlockPos(x,-61,z), (Math.abs(x)==2 ? Blocks.YELLOW_CONCRETE
                        : Blocks.SMOOTH_STONE).defaultBlockState(), 2);
                for (int y = -60; y <= -55; y++) {
                    var block = Blocks.AIR;
                    if (Math.abs(x) == 6 || z == 11) block = y == -58 ? Blocks.YELLOW_CONCRETE : Blocks.GRAY_CONCRETE;
                    if (z == 4) {
                        block = Math.abs(x) <= 2 && y <= -57 ? Blocks.LIGHT_BLUE_STAINED_GLASS_PANE :
                                Math.abs(x) == 3 || y == -56 ? Blocks.POLISHED_DEEPSLATE : Blocks.STONE_BRICKS;
                    }
                    world.setBlockAndUpdate(new BlockPos(x,y,z), block.defaultBlockState());
                }
            }
            target = EntityType.IRON_GOLEM.create(world);
            if (target == null) throw new AssertionError("range target");
            target.moveTo(.5,-60,7.5,180,0);
            target.setYHeadRot(180);
            target.setYBodyRot(180);
            target.setOldPosAndRot();
            target.setNoAi(true);
            label();
            if (!world.addFreshEntity(target)) throw new AssertionError("range spawn");
            var gun = TimelessAPI.getCommonGunIndex(SVD).orElseThrow().getGunData();
            var stack = GunItemBuilder.create().setId(SVD).setFireMode(gun.getFireModeSet().getFirst())
                    .setCount(1).setAmmoCount(10).setAmmoInBarrel(true).build(p.registryAccess());
            p.getInventory().setItem(0,stack);
            p.getInventory().selected=0;
            var operator = IGunOperator.fromLivingEntity(p);
            operator.initialData();
            operator.draw(() -> stack);
        }
        if (tick == 130) stage = 1;
        if (stage == 2 && fired == 0) {
            if (!world.getBlockState(PANE).is(Blocks.LIGHT_BLUE_STAINED_GLASS_PANE))
                throw new AssertionError("missing pane");
            var gun = TimelessAPI.getCommonGunIndex(SVD).orElseThrow().getGunData();
            var bullet = new EntityKineticBullet(world, p, p.getMainHandItem(), gun.getAmmoId(), SVD, SVD, false, gun, gun.getBulletData());
            bullet.setPos(p.getEyePosition());
            bullet.setDeltaMovement(0,0,9);
            bullet.setShotDamageMultiplier(1.2f);
            if (!world.addFreshEntity(bullet)) throw new AssertionError("range projectile");
            fired = tick;
        }
        if (fired > 0 && tick == fired + 5) {
            if (!world.getBlockState(PANE).isAir() || !world.getBlockState(PANE.east()).is(Blocks.LIGHT_BLUE_STAINED_GLASS_PANE)
                    || Math.abs(target.getHealth() - 79.48) > .02) throw new AssertionError("GLASS RANGE " + target.getHealth());
            label();
            System.out.println("GLASS RANGE PASS real SVD projectile, centre broken, adjacent intact, HP=" + target.getHealth());
        }
        if (fired > 0 && tick == fired + 24) stage = 3;
        if (tick > 450) throw new AssertionError("GLASS RANGE stalled");
    }
}

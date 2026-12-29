package dev.svocraft.test;

import com.mojang.authlib.GameProfile;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.config.client.RenderConfig;
import com.tacz.guns.entity.EntityKineticBullet;
import io.github.thefakedevs.taczextras.client.ShooterTracers;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.gameplay.TracerGeometry;
import io.github.thefakedevs.taczextras.gameplay.TracerGeometry.Span;
import io.github.thefakedevs.taczextras.network.TracerSegments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

final class TracerTest {
    private static final ResourceLocation GUN = ResourceLocation.parse("tacz:svd");
    private static final GameProfile OTHER = new GameProfile(UUID.randomUUID(), "TracerObserver");
    private static final int RANGE = 300;
    private static final int LEGACY_ID = Integer.MAX_VALUE;
    private static volatile int stage;
    private static volatile int tracerId;
    private static int firedAt;
    private static int wallBuiltAt;
    private static int sampledStage;

    static void register() {
        check(TracerGeometry.distanceSquared(Vec3.ZERO, new Vec3(-500, 300, 0), new Vec3(500, 300, 0))
                == 90_000, "segment crosses range with both endpoints outside");
        var clipped = TracerGeometry.clipToRange(new Vec3(380, 0, 0), new Vec3(400, 0, 0), Vec3.ZERO, 384);
        check(clipped != null && clipped.end().distanceTo(new Vec3(384, 0, 0)) < 1e-8, "clip at range edge");
        check(TracerGeometry.clipToRange(new Vec3(385, 0, 0), new Vec3(400, 0, 0), Vec3.ZERO, 384)
                == null, "hide fully out of range");
        var spans = TracerGeometry.loadedSpans(new Span(new Vec3(-17, 0, -17), new Vec3(1, 0, 1)),
                pos -> pos.getX() < -16 || pos.getX() >= 0);
        check(spans.size() == 2 && spans.getFirst().end().equals(new Vec3(-16, 0, -16))
                && spans.getLast().start().equals(Vec3.ZERO), "corner crossing with unloaded middle");
        var reverse = TracerGeometry.loadedSpans(new Span(new Vec3(16, 0, 0), new Vec3(-16, 0, 0)),
                pos -> pos.getX() < 0);
        check(reverse.equals(List.of(new Span(Vec3.ZERO, new Vec3(-16, 0, 0)))), "negative chunk traversal");
        System.out.println("TRACERS PASS range and unloaded chunk clipping");
        NeoForge.EVENT_BUS.addListener(TracerTest::frame);
    }

    static void client(Minecraft client, int tick) {
        client.options.hideGui = true;
        if (!client.isWindowActive()) client.setWindowActive(true);
        if (stage == 0 && tick > 40 && client.level.hasChunkAt(new BlockPos(0, -59, RANGE))) stage = 1;
        if (stage == 9) {
            System.out.println("TRACERS DONE");
            client.stop();
        }
        check(tick < 900, "timed out at stage " + stage);
    }

    static void server(ServerPlayer player, int tick) {
        var level = player.serverLevel();
        if (tick == 1) {
            level.setDayTime(6000);
            level.setWeatherParameters(12000, 0, false, false);
            level.setChunkForced(-1, RANGE / 16, true);
            level.setChunkForced(0, RANGE / 16, true);
            level.setBlockAndUpdate(new BlockPos(12, -59, RANGE), Blocks.STONE.defaultBlockState());
        }
        int next = stage;
        if (next == 7 && wallBuiltAt == 0) {
            for (int x = -4; x <= 4; x++) {
                for (int y = -60; y <= -55; y++) {
                    level.setBlockAndUpdate(new BlockPos(x, y, 16), Blocks.STONE.defaultBlockState());
                }
            }
            wallBuiltAt = tick;
        }
        if (next != 1 && next != 3 && next != 5 && (next != 7 || tick - wallBuiltAt < 25)) return;
        if (tick - firedAt < 12) return;
        check(player.connection.hasChannel(TracerSegments.Nearby.TYPE), "observer channel negotiated");
        check(player.connection.hasChannel(TracerSegments.TYPE), "legacy channel negotiated");
        Vec3 start = new Vec3(-9, player.getEyeY(), RANGE + .5);
        if (next >= 5) {
            tracerId = LEGACY_ID;
            PacketDistributor.sendToPlayer(player, new TracerSegments(level.dimension().location(), List.of(
                    new TracerSegments.Segment(LEGACY_ID, 1, start, start.add(20, 0, 0),
                            TracerSegments.Style.STANDARD, 8, true))));
        } else {
            var owner = next == 1 ? player : FakePlayerFactory.get(level, OTHER);
            var gun = TimelessAPI.getCommonGunIndex(GUN).orElseThrow().getGunData();
            var stack = GunItemBuilder.create().setId(GUN).setFireMode(gun.getFireModeSet().getFirst())
                    .setCount(1).setAmmoCount(1).setAmmoInBarrel(true).build(level.registryAccess());
            owner.getInventory().setItem(0, stack);
            owner.getInventory().selected = 0;
            var operator = IGunOperator.fromLivingEntity(owner);
            operator.initialData();
            operator.draw(() -> stack);
            var bullet = new EntityKineticBullet(level, owner, stack, gun.getAmmoId(), GUN, GUN, true, gun,
                    gun.getBulletData());
            bullet.setPos(start);
            bullet.setDeltaMovement(20, 0, 0);
            tracerId = bullet.getId();
            check(level.addFreshEntity(bullet), "spawn tracer");
        }
        firedAt = tick;
        stage = next + 1;
    }

    private static void frame(RenderFrameEvent.Post event) {
        int current = stage;
        if (current != 2 && current != 4 && current != 6 && current != 8) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.screen != null || !ShooterTracers.replaces(mc.level, tracerId,
                mc.getTimer().getGameTimeDeltaPartialTick(false))) return;
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            int width = image.getWidth();
            int height = image.getHeight();
            int bright = 0;
            int longestHalo = 0;
            for (int y = height / 2 - 12; y <= height / 2 + 12; y++) {
                int haloRun = 0;
                for (int x = width * 45 / 100; x < width * 55 / 100; x++) {
                    int color = image.getPixelRGBA(x, y);
                    int r = color & 255;
                    int g = (color >> 8) & 255;
                    int b = (color >> 16) & 255;
                    if (r >= 180 && g >= 140 && r >= g && g - b >= 32) bright++;
                    // A subpixel rifle core can straddle two rows at 1080p. Require a continuous
                    // orange ribbon matching the expected blend over the sky just above the shot.
                    int sky = image.getPixelRGBA(x, y - 6);
                    boolean halo = r > g && g > b && r - (sky & 255) >= 20
                            && blends(r, sky & 255, 255)
                            && blends(g, (sky >> 8) & 255, 127)
                            && blends(b, (sky >> 16) & 255, 34);
                    haloRun = halo ? haloRun + 1 : 0;
                    longestHalo = Math.max(longestHalo, haloRun);
                }
            }
            if (current == 8) {
                check(mc.level.getBlockState(new BlockPos(0, -59, 16)).is(Blocks.STONE), "missing test wall");
                check(bright == 0 && longestHalo == 0, "tracer visible through opaque blocks");
                System.out.println("TRACERS PASS opaque wall occludes the tracer");
            } else if (bright < 5 && (current == 6 || longestHalo < 8)) {
                if (sampledStage != current) {
                    sampledStage = current;
                    image.writeToFile(Path.of("tracer-stage-" + current + ".png"));
                }
                return;
            } else {
                String mode = current == 2 ? "shooter V3" : current == 4 ? "observer V3" : "legacy V2";
                System.out.printf("TRACERS PASS %s at %d blocks, %dx%d, limit %d FPS, %d bright pixels, %d consecutive halo pixels%n",
                        mode, RANGE, width, height, mc.options.framerateLimit().get(), bright, longestHalo);
                image.writeToFile(Path.of("tracer-visible-" + current + ".png"));
            }
        } catch (IOException e) {
            throw new AssertionError("Saving tracer diagnostic frame", e);
        }
        TaczExtrasConfig.CLIENT.showShooterTracers.set(current != 2);
        RenderConfig.FIRST_PERSON_BULLET_TRACER_ENABLE.set(current != 2);
        stage = current + 1;
    }

    private static boolean blends(int actual, int background, int foreground) {
        // SVD outer ribbon has alpha 120 * 1.1 / 255. Allow sky gradient and framebuffer rounding.
        return Math.abs(actual - (background + (foreground - background) * (132.0 / 255))) <= 4;
    }

    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError("TRACERS FAIL " + message);
    }
}

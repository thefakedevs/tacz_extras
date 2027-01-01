package dev.svocraft.test;

import com.atsuishio.superbwarfare.entity.projectile.GunGrenadeEntity;
import com.atsuishio.superbwarfare.init.ModItems;
import com.mojang.blaze3d.platform.InputConstants;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunShootEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.AttachmentItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.client.gui.GunRefitScreen;
import com.tacz.guns.client.input.AimKey;
import com.tacz.guns.client.input.ReloadKey;
import com.tacz.guns.client.input.ShootKey;
import com.tacz.guns.client.input.ZoomKey;
import com.tacz.guns.client.renderer.scope.ScopeThermalRenderer;
import com.tacz.guns.util.InputExtraCheck;
import com.tacz.guns.util.math.MathUtil;
import com.tacz.guns.util.time.GunTime;
import dev.svocraft.test.mixin.MouseGrabAccessor;
import io.github.thefakedevs.taczextras.client.UnderbarrelClient;
import io.github.thefakedevs.taczextras.client.UnderbarrelSight;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel.Launcher;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel.Mount;
import io.github.thefakedevs.taczextras.network.UnderbarrelAction;
import io.github.thefakedevs.taczextras.network.UnderbarrelMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class UnderbarrelTest {
    private static final boolean CAPTURE = Boolean.getBoolean("svo.underbarrel.capture");
    private static final boolean FAMILY = Boolean.getBoolean("svo.underbarrel.family");
    private static final boolean SPRINT = Boolean.getBoolean("svo.underbarrel.sprint");
    private static final boolean VEHICLE = Boolean.getBoolean("svo.underbarrel.vehicle");
    private static final List<Mount> RIFLES = List.of(Mount.M4A1, Mount.AK12, Mount.M16A4, Mount.MK18,
            Mount.URGI, Mount.AK74M, Mount.M4A1);
    private static final int GRENADES = RIFLES.size();
    private int handBefore;
    private static boolean handDrawn;
    private static boolean flightDrawn;
    private final List<CompletableFuture<Void>> writes = new ArrayList<>();
    private int frames;
    private int handFrames;
    private int flightFrames;
    private long recordStart;
    private final boolean play;
    private final UnderbarrelVehicleTest vehicleTest = VEHICLE ? new UnderbarrelVehicleTest() : null;
    private boolean worldStarted;
    private volatile int serverTicks;
    private int reloadRequested;
    private long lastFrame;
    private volatile boolean ready;
    private volatile int shots;
    private volatile GunGrenadeEntity projectile;
    private GunGrenadeEntity clientProjectile;
    private Vec3 requestedDirection;
    private volatile Vec3 serverDirection;
    private volatile Vec3 launchVelocity;
    private Vec3 receivedVelocity;
    private boolean capturedFlight;
    private boolean capturedArc;
    private int rifleAmmoBeforeArc;
    private volatile long pressedAt;
    private volatile long shotDelay;
    private volatile int rifleShots;
    private int rifleAttempts;
    private long recoilAt;
    private boolean sprintDuringRecoil;
    private int fireSounds;
    private int reloadSounds;
    private int age;
    private int step;
    private int wait;

    private UnderbarrelTest(boolean play) {
        this.play = play;
    }

    static void register(boolean play) {
        var test = new UnderbarrelTest(play);
        NeoForge.EVENT_BUS.addListener(test::clientTick);
        NeoForge.EVENT_BUS.addListener(test::serverTick);
        if (!play) {
            NeoForge.EVENT_BUS.addListener(test::onProjectile);
            if (SPRINT) NeoForge.EVENT_BUS.addListener(test::onRifleShot);
            NeoForge.EVENT_BUS.addListener(test::onSound);
            NeoForge.EVENT_BUS.addListener(test::afterFrame);
        }
    }

    private void serverTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.getServer().isSingleplayer()
                || ++serverTicks != 20) return;
        var inventory = player.getInventory();
        if (play || FAMILY || SPRINT || VEHICLE) equipFamily(player);
        else equipAk(player);
        inventory.selected = 0;
        player.setGameMode(play ? GameType.CREATIVE : GameType.SURVIVAL);
        var level = player.serverLevel();
        player.getServer().setDifficulty(Difficulty.PEACEFUL, true);
        level.setDayTime(6000);
        level.setWeatherParameters(12000, 0, false, false);
        player.connection.teleport(.5, -59, .5, 0, -6);
        // Horizontal distances from the spawn point, from left to right.
        target(player, 7, 24);   // 25
        target(player, 0, 50);   // 50
        target(player, -21, 72); // 75
        target(player, -60, 80); // 100
        inventory.setChanged();
        player.inventoryMenu.broadcastChanges();
        ready = true;
        System.out.println("UNDERBARREL PASS pack, installation, compatibility and range ready");
    }

    private void equipFamily(ServerPlayer player) {
        var inventory = player.getInventory();
        var gp = AttachmentItemBuilder.create().setId(Launcher.GP25.id).build();
        var m203 = AttachmentItemBuilder.create().setId(Launcher.M203.id).build();
        var standard = AttachmentItemBuilder.create().setId(ResourceLocation.parse("tacz:grip_rk6")).build();
        var optic = AttachmentItemBuilder.create().setId(ResourceLocation.parse("tacz:scope_hamr")).build();
        for (int i = 0; i < RIFLES.size(); i++) {
            Mount mount = RIFLES.get(i);
            var mode = mount == Mount.M16A4 ? FireMode.BURST : FireMode.AUTO;
            if (SPRINT && mount == Mount.M4A1) mode = FireMode.SEMI;
            var stack = GunItemBuilder.create().setId(mount.gunId).setFireMode(mode)
                    .setAmmoCount(30).setAmmoInBarrel(false).build(player.registryAccess());
            var gun = IGun.getIGunOrNull(stack);
            boolean kalash = mount == Mount.AK74M || mount == Mount.AK12;
            check(gun.allowAttachmentType(stack, AttachmentType.GRIP), mount + " original grip slot");
            check(gun.allowAttachment(stack, gp) == kalash && gun.allowAttachment(stack, m203) != kalash,
                    mount + " correct launcher family");
            check(gun.allowAttachment(stack, standard) && !Underbarrel.installed(stack), mount + " ordinary grip");
            if (!play && (mount == Mount.AK12 || SPRINT && mount == Mount.M4A1)) {
                gun.setCurrentAmmoCount(stack, 29);
                gun.setBulletInBarrel(stack, true);
            }
            if (!play && (mount == Mount.MK18 || mount == Mount.URGI)) {
                var extended = AttachmentItemBuilder.create().setId(ResourceLocation.parse("tacz:extended_mag_1")).build();
                check(gun.allowAttachment(stack, extended), mount + " 40 round magazine");
                gun.installAttachment(player.registryAccess(), stack, extended);
                gun.setCurrentAmmoCount(stack, mount == Mount.URGI ? 40 : 30);
            }
            if (i == RIFLES.size() - 1) {
                check(gun.allowAttachment(stack, optic), "M4A1 accepts HAMR");
                gun.installAttachment(player.registryAccess(), stack, optic.copy());
            }
            gun.installAttachment(player.registryAccess(), stack, (kalash ? gp : m203).copy());
            check(Underbarrel.mount(stack) == mount && !Underbarrel.loaded(player.registryAccess(), stack),
                    mount + " empty launcher mounted");
            inventory.setItem(i, stack);
        }
        for (String id : List.of("ak47", "rpk", "m16a1", "hk416d", "scar_l")) {
            var unsupported = GunItemBuilder.create().setId(ResourceLocation.parse("tacz:" + id))
                    .setFireMode(FireMode.SEMI).build(player.registryAccess());
            var gun = IGun.getIGunOrNull(unsupported);
            check(!gun.allowAttachment(unsupported, gp) && !gun.allowAttachment(unsupported, m203),
                    id + " no extra mounts");
        }
        inventory.setItem(7, new ItemStack(ModItems.GRENADE_40MM.get(), play ? 16 : GRENADES));
        inventory.setItem(8, m203.copy());
        inventory.setItem(9, gp.copy());
        inventory.setItem(10, standard);
        inventory.setItem(11, optic);
        int slot = 12;
        for (String id : List.of("sight_552", "scope_lpvo_1_6", "scope_reap_ir")) {
            inventory.setItem(slot++, AttachmentItemBuilder.create().setId(ResourceLocation.parse("tacz:" + id)).build());
        }
        for (Mount mount : List.of(Mount.AK74M, Mount.M4A1)) {
            var ammo = TimelessAPI.getCommonGunIndex(mount.gunId).orElseThrow().getGunData().getAmmoId();
            // Stacks above 99 cannot be encoded when Minecraft saves the test player.
            for (int i = 0; i < 2; i++) {
                inventory.setItem(slot++, AmmoItemBuilder.create().setId(ammo).setCount(60).build());
            }
        }
        inventory.save(new net.minecraft.nbt.ListTag());
        System.out.println("UNDERBARREL PASS launcher pairings and unmodified unsupported rifles");
    }

    private void equipAk(ServerPlayer player) {
        check(TimelessAPI.getCommonAttachmentIndex(Launcher.GP25.id).isPresent(), "gunpack index");
        var weapon = GunItemBuilder.create().setId(Mount.AK74M.gunId).setFireMode(FireMode.AUTO)
                .setAmmoCount(play ? 30 : 0).setAmmoInBarrel(false).build(player.registryAccess());
        var plain = weapon.copy();
        var attachment = AttachmentItemBuilder.create().setId(Launcher.GP25.id).build();
        IGun gun = IGun.getIGunOrNull(weapon);
        check(gun.allowAttachment(weapon, attachment), "AK-74M accepts GP-25");
        var m4 = GunItemBuilder.create().setId(ResourceLocation.parse("tacz:m4a1"))
                .setFireMode(FireMode.AUTO).build(player.registryAccess());
        check(!IGun.getIGunOrNull(m4).allowAttachment(m4, attachment), "M4A1 rejects GP-25");
        var rk6 = AttachmentItemBuilder.create().setId(ResourceLocation.parse("tacz:grip_rk6")).build();
        check(gun.allowAttachment(weapon, rk6), "standard grip compatibility retained");
        gun.installAttachment(player.registryAccess(), weapon, attachment);
        check(Underbarrel.installed(weapon) && !Underbarrel.loaded(player.registryAccess(), weapon), "empty attachment");
        var inventory = player.getInventory();
        inventory.setItem(0, weapon);
        inventory.setItem(1, plain);
        inventory.setItem(2, new ItemStack(ModItems.GRENADE_40MM.get(), play ? 16 : 6));
        inventory.setItem(3, attachment.copy());
        int nextSlot = 4;
        for (String id : List.of("scope_hamr", "sight_552", "scope_lpvo_1_6", "scope_reap_ir")) {
            var scoped = weapon.copy();
            var optic = AttachmentItemBuilder.create().setId(ResourceLocation.parse("tacz:" + id)).build();
            check(gun.allowAttachment(scoped, optic), "AK-74M accepts " + id);
            gun.installAttachment(player.registryAccess(), scoped, optic);
            check(Underbarrel.installed(scoped), "sight and GP-25 coexist");
            inventory.setItem(nextSlot++, scoped);
        }
        var rifleAmmo = TimelessAPI.getCommonGunIndex(Mount.AK74M.gunId).orElseThrow().getGunData().getAmmoId();
        inventory.setItem(8, AmmoItemBuilder.create().setId(rifleAmmo).setCount(30).build());
    }

    private static void target(ServerPlayer player, int centerX, int z) {
        var level = player.serverLevel();
        int width = centerX == 0 ? 6 : 4;
        for (int x = -width; x <= width; x++) {
            for (int y = -4; y <= 4; y++) {
                int radius = x * x + y * y;
                var block = radius == 0 ? Blocks.ORANGE_CONCRETE : radius <= 5 ? Blocks.WHITE_CONCRETE
                        : radius <= 10 ? Blocks.GRAY_CONCRETE : Blocks.LIGHT_GRAY_CONCRETE;
                var pos = new BlockPos(centerX + x, y - 56, z);
                level.setBlockAndUpdate(pos, block.defaultBlockState());
                level.setBlockAndUpdate(pos.south(), Blocks.REINFORCED_DEEPSLATE.defaultBlockState());
            }
        }
    }

    private void onRifleShot(GunShootEvent event) {
        var player = event.getShooter();
        System.out.println("UB_SPRINT native M4A1 side=" + (player instanceof ServerPlayer ? "server" : "client")
                + " delayMs=" + (GunTime.nowMillis() - pressedAt)
                + " sprint=" + player.isSprinting() + " remaining=" + IGunOperator.fromLivingEntity(player).getSynSprintTime());
        if (player instanceof ServerPlayer) rifleShots++;
    }

    private void onProjectile(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof GunGrenadeEntity shell)) return;
        if (event.getLevel().isClientSide()) {
            clientProjectile = shell;
            receivedVelocity = shell.getDeltaMovement();
            return;
        }
        check(shell.getOwner() instanceof ServerPlayer, "native SBW grenade has player owner");
        if (SPRINT) {
            var shooter = (ServerPlayer) shell.getOwner();
            shotDelay = GunTime.nowMillis() - pressedAt;
            var op = IGunOperator.fromLivingEntity(shooter);
            System.out.println("UB_SPRINT spawn delayMs=" + shotDelay + " sprint=" + shooter.isSprinting()
                    + " remaining=" + op.getSynSprintTime());
            check(!shooter.isSprinting() && op.getSynSprintTime() == 0, "server raised before firing");
        }
        serverDirection = shell.getOwner().getLookAngle();
        launchVelocity = shell.getDeltaMovement();
        projectile = shell;
        shots++;
    }

    private void onSound(PlaySoundEvent event) {
        var sound = event.getSound();
        if (sound == null || !sound.getLocation().getNamespace().equals("superbwarfare")) return;
        String path = sound.getLocation().getPath();
        if (path.equals("m_79_fire_1p") || path.equals("m_79_reload_empty")) {
            check(Minecraft.getInstance().getSoundManager().getSoundEvent(sound.getLocation()) != null,
                    "SBW sound resolves on the client");
            if (path.equals("m_79_fire_1p")) {
                fireSounds++;
                if (SPRINT) {
                    recoilAt = GunTime.nowMillis();
                    sprintDuringRecoil = Minecraft.getInstance().player.isSprinting();
                    System.out.println("UB_SPRINT sound delayMs=" + (recoilAt - pressedAt)
                            + " sprint=" + sprintDuringRecoil);
                }
            } else reloadSounds++;
        }
    }

    private void clientTick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        if (!worldStarted && client.screen instanceof TitleScreen && client.getOverlay() == null) {
            worldStarted = true;
            if (!play) GLFW.glfwHideWindow(client.getWindow().getWindow());
            String name = "Underbarrel-" + System.currentTimeMillis();
            client.createWorldOpenFlows().createFreshLevel(name, MinecraftServer.DEMO_SETTINGS,
                    new WorldOptions(42L, false, false),
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                            .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), client.screen);
            return;
        }
        if (!worldStarted || !client.hasSingleplayerServer() || client.player == null || !ready) return;
        if (client.screen != null && client.screen.getClass().getSimpleName().equals("DemoIntroScreen")) {
            client.setScreen(null);
        }
        if (client.screen instanceof GunRefitScreen && !play && --wait <= 0) {
            screenshot(client, "underbarrel-refit.png");
            writes.forEach(CompletableFuture::join);
            System.out.println("UNDERBARREL DONE");
            client.stop();
            return;
        }
        if (client.getOverlay() != null || client.screen != null) return;
        if (play) {
            if (age++ == 0) {
                System.out.println("UNDERBARREL PLAY ready");
            }
            return;
        }
        if (!client.isWindowActive()) client.setWindowActive(true);
        if ((FAMILY || SPRINT || VEHICLE || step >= 14) && !client.mouseHandler.isMouseGrabbed()) {
            ((MouseGrabAccessor) client.mouseHandler).svoTest$setMouseGrabbed(true);
        }
        if (++age > 2_500) throw new AssertionError("UNDERBARREL timed out at step " + step);
        if (clientProjectile != null && receivedVelocity != null && receivedVelocity.lengthSqr() == 0) {
            receivedVelocity = clientProjectile.getDeltaMovement();
        }
        if (SPRINT && recoilAt != 0 && GunTime.nowMillis() - recoilAt < 100) {
            sprintDuringRecoil |= client.player.isSprinting();
        }
        if (--wait > 0) return;
        var player = client.player;
        var stack = player.getMainHandItem();
        boolean loaded = Underbarrel.loaded(player.registryAccess(), stack);
        int reserve = Underbarrel.reserve(player.getInventory());
        if (VEHICLE) {
            if (serverTicks >= 110 && vehicleTest.tick(client, loaded, reserve, shots, fireSounds,
                    file -> screenshot(client, file))) {
                client.setScreen(new GunRefitScreen());
                next(8);
            }
            return;
        }
        if (SPRINT) {
            sprintTick(client, stack, loaded, reserve);
            return;
        }
        if (FAMILY) {
            familyTick(client, stack, loaded, reserve);
            return;
        }
        switch (step) {
            case 0 -> {
                if (!Underbarrel.installed(stack)) return;
                check(client.getConnection().hasChannel(UnderbarrelAction.TYPE), "client/server channel");
                check(client.getConnection().hasChannel(UnderbarrelMotion.TYPE), "confirmed animation channel");
                check(TimelessAPI.getClientAttachmentIndex(Launcher.GP25.id).isPresent(), "model index on client");
                check(reserve == 6, "initial reserve");
                next(45);
            }
            case 1 -> {
                client.getToasts().clear();
                client.gui.getChat().clearMessages(false);
                fireLauncher();
                next(9);
            }
            case 2 -> {
                check(shots == 0 && !loaded && reserve == 6 && fireSounds == 0, "empty shot");
                reloadRequested = serverTicks;
                key(GLFW.GLFW_KEY_R, GLFW.GLFW_MOD_SHIFT);
                key(GLFW.GLFW_KEY_R, GLFW.GLFW_MOD_SHIFT);
                next(10);
            }
            case 3 -> {
                check(shots == 0 && !loaded && reserve == 6, "no early consumption and Shift never fires");
                next(Underbarrel.RELOAD_TICKS + 8);
            }
            case 4 -> {
                // World generation can stall the integrated server while client ticks keep running.
                if (!loaded && serverTicks - reloadRequested < Underbarrel.RELOAD_TICKS + 30) return;
                check(loaded && reserve == 5 && reloadSounds == 1, "Shift+R loads one charge with reload sound, "
                        + "loaded=" + loaded + ", reserve=" + reserve + ", sounds=" + reloadSounds);
                next(8);
            }
            case 5 -> {
                check(loaded && reserve == 5 && shots == 0, "one charge loaded");
                screenshot(client, "underbarrel-loaded.png");
                PacketDistributor.sendToServer(new UnderbarrelAction(false, 1));
                next(8);
            }
            case 6 -> {
                check(loaded && shots == 0, "stale slot rejected");
                fireLauncher();
                fireLauncher();
                next(24);
            }
            case 7 -> {
                check(shots == 1 && !loaded && reserve == 5, "one SBW projectile, no duplicate");
                check(IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack) == 0, "rifle ammo unaffected");
                check(projectile != null && projectile.getExploded(), "contact detonation at range");
                check(fireSounds == 1, "shooter receives one native first-person shot");
                check(capturedFlight, "native SBW grenade renderer submitted the shot");
                check(handFrames > 1 && flightFrames > 1, "grenade mesh submitted in hand and flight");
                System.out.println("UNDERBARREL PASS mesh frames in hand=" + handFrames + " flying=" + flightFrames);
                screenshot(client, "underbarrel-empty.png");
                key(GLFW.GLFW_KEY_R, GLFW.GLFW_MOD_SHIFT);
                next(9);
            }
            case 8 -> {
                selectSlot(client, 1);
                next(Underbarrel.RELOAD_TICKS + 8);
            }
            case 9 -> {
                check(!Underbarrel.installed(stack) && reserve == 5, "switch cancelled reload without spending");
                check(!takesPlainReload(), "ordinary rifle keeps its reload binding");
                screenshot(client, "underbarrel-no-attachment.png");
                selectSlot(client, 0);
                next(24);
            }
            case 10 -> {
                check(Underbarrel.installed(stack) && !loaded && reserve == 5, "cancellation persisted");
                check(!takesPlainReload(), "empty rifle gets reload priority");
                System.out.println("UNDERBARREL primary input in hidden window, mouse grabbed="
                        + client.mouseHandler.isMouseGrabbed() + ", active=" + client.isWindowActive());
                key(GLFW.GLFW_KEY_R, 0);
                next(100);
            }
            case 11 -> {
                check(!loaded && reserve == 5 && IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack) > 0,
                        "plain R reloads the rifle, loaded=" + loaded + ", reserve=" + reserve
                                + ", magazine=" + IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack));
                System.out.println("UNDERBARREL PASS separate bindings, primary reload, accounting, first-person audio, projectile and mesh");
                rifleAmmoBeforeArc = IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack);
                player.setYRot(-55);
                player.setXRot(-14);
                next(13);
            }
            case 12 -> {
                reloadRequested = serverTicks;
                key(GLFW.GLFW_KEY_R, GLFW.GLFW_MOD_SHIFT);
                next(Underbarrel.RELOAD_TICKS + 12);
            }
            case 13 -> {
                if (!loaded && serverTicks - reloadRequested < Underbarrel.RELOAD_TICKS + 30) return;
                check(loaded && reserve == 4 && shots == 1, "can reload again after an interrupted load");
                fireLauncher();
                next(48);
            }
            case 14 -> {
                check(shots == 2 && !loaded && reserve == 4 && fireSounds == 2, "second shot accounted once");
                check(IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack) == rifleAmmoBeforeArc,
                        "rifle stays loaded after underbarrel shot");
                check(capturedArc, "projectile rendered against the sky beyond 40 blocks");
                System.out.println("UNDERBARREL PASS second shot, visible arc beyond 40 blocks and unchanged rifle magazine");
                player.setYRot(0);
                player.setXRot(-6);
                zoomKey();
                check(!UnderbarrelSight.selected(), "switch outside ADS ignored");
                aim(client, true);
                next(24);
            }
            case 15 -> {
                if (!sight(client, "iron", false, 1.33f)) return;
                zoomKey();
                next(15);
            }
            case 16 -> {
                if (!sight(client, "gp25", true, 1.33f)) return;
                zoomKey();
                next(15);
            }
            case 17 -> {
                if (!sight(client, "iron-back", false, 1.33f)) return;
                aim(client, false);
                selectSlot(client, 4);
                next(32);
            }
            case 18 -> {
                aim(client, true);
                next(24);
            }
            case 19 -> {
                if (!sight(client, "hamr", false, 3.25f)) return;
                zoomKey();
                next(18);
            }
            case 20 -> {
                if (!sight(client, "hamr-dot", false, 1.25f)) return;
                zoomKey();
                next(16);
            }
            case 21 -> {
                if (!sight(client, "hamr-gp25", true, 1.33f)) return;
                zoomKey();
                next(20);
            }
            case 22 -> {
                if (!sight(client, "hamr-back", false, 3.25f)) return;
                aim(client, false);
                selectSlot(client, 5);
                next(32);
            }
            case 23 -> {
                aim(client, true);
                next(24);
            }
            case 24 -> {
                if (!sight(client, "dot", false, 1.5f)) return;
                zoomKey();
                next(16);
            }
            case 25 -> {
                if (!sight(client, "dot-gp25", true, 1.33f)) return;
                aim(client, false);
                selectSlot(client, 1);
                next(32);
            }
            case 26 -> {
                check(!UnderbarrelSight.selected() && !Underbarrel.installed(stack), "slot change clears launcher view");
                aim(client, true);
                next(20);
            }
            case 27 -> {
                zoomKey();
                check(!UnderbarrelSight.selected(), "plain AK unaffected");
                aim(client, false);
                selectSlot(client, 0);
                next(30);
            }
            case 28 -> {
                check(!UnderbarrelSight.selected(), "initial aim restored");
                System.out.println("UNDERBARREL PASS iron, HAMR zoom and dot, GP-25, zoom wrap, slot change, plain AK");
                selectSlot(client, 6);
                next(30);
            }
            case 29, 35, 40 -> {
                aim(client, true);
                next(24);
            }
            case 30 -> cycle(client, "lpvo-high", false, 6.25f);
            case 31 -> cycle(client, "lpvo-mid", false, 3.25f);
            case 32 -> cycle(client, "lpvo-low", false, 1.25f);
            case 33 -> {
                check(!scrollZoom(), "scroll is not taken by the LPVO on the GP-25");
                cycle(client, "lpvo-gp25", true, 1.33f);
            }
            case 34 -> {
                if (!sight(client, "lpvo-back", false, 6.25f)) return;
                if (net.neoforged.fml.ModList.get().isLoaded("taczadditions")) {
                    check(scrollZoom(), "variable zoom restored after GP-25");
                }
                aim(client, false);
                selectSlot(client, 7);
                next(30);
            }
            case 36 -> cycle(client, "thermal", false, 2.5f);
            case 37 -> cycle(client, "thermal-high", false, 4);
            case 38 -> {
                check(!ScopeThermalRenderer.enabled(), "thermal imaging disabled on launcher sight");
                cycle(client, "thermal-gp25", true, 1.33f);
            }
            case 39 -> {
                if (!sight(client, "thermal-back", false, 2.5f)) return;
                System.out.println("UNDERBARREL PASS LPVO, REAP-IR, restoring magnification and sensitivity");
                aim(client, false);
                selectSlot(client, 0);
                next(30);
            }
            case 41 -> cycle(client, "before-load", false, 1.33f);
            case 42 -> {
                if (!sight(client, "gp25-before-load", true, 1.33f)) return;
                reloadRequested = serverTicks;
                key(GLFW.GLFW_KEY_R, GLFW.GLFW_MOD_SHIFT);
                next(22);
            }
            case 43 -> {
                check(!loaded && reserve == 4, "no early consumption while aiming");
                check(IClientPlayerGunOperator.fromLocalPlayer(player).getClientAimingProgress(1) < .01f,
                        "lowered to load with ADS held");
                zoomKey();
                check(UnderbarrelSight.selected(), "no sight switches during load");
                screenshot(client, "aim-gp25-loading.png");
                next(Underbarrel.RELOAD_TICKS - 5);
            }
            case 44 -> {
                if (!loaded && serverTicks - reloadRequested < Underbarrel.RELOAD_TICKS + 30) return;
                check(loaded && reserve == 3 && shots == 2, "one round loaded in ADS");
                if (!sight(client, "gp25-loaded", true, 1.33f)) return;
                fireLauncher();
                next(24);
            }
            case 45 -> {
                check(shots == 3 && !loaded && reserve == 3 && fireSounds == 3, "one shot from launcher sight");
                check(IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack) == rifleAmmoBeforeArc,
                        "rifle magazine retained after aimed launch");
                if (!sight(client, "gp25-fired", true, 1.33f)) return;
                aim(client, false);
                next(15);
            }
            case 46 -> {
                zoomKey();
                check(UnderbarrelSight.selected(), "retain selection when not aiming");
                aim(client, true);
                next(24);
            }
            case 47 -> {
                if (!sight(client, "gp25-return", true, 1.33f)) return;
                zoomKey();
                next(16);
            }
            case 48 -> {
                if (!sight(client, "rifle-return", false, 1.33f)) return;
                aim(client, false);
                System.out.println("UNDERBARREL PASS reload, return to sight and fire in ADS, preserve selection");
                selectSlot(client, 4);
                next(30);
            }
            case 49 -> {
                aim(client, true);
                next(24);
            }
            case 50 -> cycle(client, "hamr-again", false, 3.25f);
            case 51 -> cycle(client, "hamr-again-dot", false, 1.25f);
            case 52 -> {
                if (!sight(client, "hamr-before-load", true, 1.33f)) return;
                reloadRequested = serverTicks;
                key(GLFW.GLFW_KEY_R, GLFW.GLFW_MOD_SHIFT);
                next(22);
            }
            case 53 -> {
                screenshot(client, "aim-hamr-loading.png");
                aim(client, false);
                next(Underbarrel.RELOAD_TICKS - 5);
            }
            case 54 -> {
                if (!loaded && serverTicks - reloadRequested < Underbarrel.RELOAD_TICKS + 30) return;
                check(loaded && reserve == 2, "one charge loaded with HAMR");
                check(IClientPlayerGunOperator.fromLocalPlayer(player).getClientAimingProgress(1) < .01f,
                        "releasing aim during reload stays at hip");
                screenshot(client, "aim-hamr-released.png");
                aim(client, true);
                next(23);
            }
            case 55 -> {
                if (!sight(client, "hamr-loaded", true, 1.33f)) return;
                aim(client, false);
                selectSlot(client, 0);
                next(30);
            }
            case 56 -> {
                check(!UnderbarrelSight.selected() && !loaded && reserve == 2, "charge stays with its own GP-25");
                System.out.println("UNDERBARREL PASS release aim during load, restore HAMR side sight, separate charges");
                client.setScreen(new GunRefitScreen());
                next(8);
            }
        }
    }

    static void runForward(Minecraft client, boolean down) {
        client.options.keyUp.setDown(down);
        client.options.keySprint.setDown(down);
    }

    private void sprintTick(Minecraft client, ItemStack stack, boolean loaded, int reserve) {
        var player = client.player;
        var gun = IGun.getIGunOrNull(stack);
        float remaining = IGunOperator.fromLivingEntity(player).getSynSprintTime();
        switch (step) {
            case 0 -> {
                if (Underbarrel.mount(stack) != Mount.M4A1 || serverTicks < 95) return;
                next(30);
            }
            case 1 -> {
                client.getToasts().clear();
                client.gui.getChat().clearMessages(false);
                runForward(client, true);
                next(24);
            }
            case 2 -> {
                check(player.isSprinting() && remaining > .15f, "sprinting with M4A1, remaining=" + remaining);
                fireLauncher();
                next(5);
            }
            case 3 -> {
                check(player.isSprinting() && shots == 0, "empty launcher does not interrupt sprint");
                rifleAmmoBeforeArc = gun.getCurrentAmmoCount(stack);
                pressedAt = GunTime.nowMillis();
                rifleAttempts++;
                ShootKey.SHOOT_KEY.setDown(true);
                next(1);
            }
            case 4 -> {
                if (rifleShots == 0 && wait > -16) return;
                ShootKey.SHOOT_KEY.setDown(false);
                // On a fresh world TaCZ can request clock resynchronization on the first
                // rifle trigger. Retry only the reference shot, never the launcher press.
                if (rifleShots == 0 && rifleAttempts == 1) {
                    step = 3;
                    wait = 20;
                    return;
                }
                check(rifleShots == 1, "one reference rifle shot, fired=" + rifleShots + " remaining=" + remaining);
                runForward(client, false);
                next(18);
            }
            case 5, 11 -> {
                if (step == 5) check(gun.getCurrentAmmoCount(stack) == rifleAmmoBeforeArc - 1,
                        "one reference rifle round spent");
                if (!Underbarrel.canOperate(player) && wait > -40) return;
                check(Underbarrel.canOperate(player), "rifle ready for reload at step " + step);
                if (step == 11) check(takesPlainReload(), "full AK-12 routes R to the launcher");
                reloadRequested = serverTicks;
                key(GLFW.GLFW_KEY_R, step == 5 ? GLFW.GLFW_MOD_SHIFT : 0);
                next(Underbarrel.RELOAD_TICKS + 8);
            }
            case 6, 12, 14 -> {
                if (step == 14 && player.getInventory().selected == 2) {
                    check(shots == 1, "slot switch cancels raise");
                    selectSlot(client, 1);
                    wait = 32;
                    return;
                }
                // Reload progress follows the integrated server even when world generation stalls it.
                if (step != 14 && !loaded && serverTicks - reloadRequested < Underbarrel.RELOAD_TICKS + 30) return;
                check(loaded, "charge ready before sprint at step " + step + ", server ticks since R="
                        + (serverTicks - reloadRequested) + ", reserve=" + reserve);
                runForward(client, true);
                next(23);
            }
            case 7 -> {
                check(player.isSprinting() && remaining > .15f, "full sprint for server guard");
                PacketDistributor.sendToServer(new UnderbarrelAction(false, player.getInventory().selected));
                next(7);
            }
            case 8, 15 -> {
                check(loaded && player.isSprinting() && remaining > .15f, "charged and running at step " + step);
                check(shots == (step == 8 ? 0 : 1), "premature fire rejected");
                rifleAmmoBeforeArc = gun.getCurrentAmmoCount(stack);
                receivedVelocity = null;
                pressedAt = GunTime.nowMillis();
                fireLauncher();
                if (step == 8) fireLauncher();
                next(1);
            }
            case 9, 16 -> {
                check(loaded && !player.isSprinting() && remaining > 0, "raised before release at step " + step);
                player.setYRot(step == 9 ? -6 : 8);
                requestedDirection = player.getLookAngle();
                next(16);
            }
            case 10, 17 -> {
                int expected = step == 10 ? 1 : 2;
                String name = step == 10 ? "M203" : "GP25";
                if (!player.isSprinting() && wait > -12) return;
                check(!loaded && shots == expected && fireSounds == expected && reserve == GRENADES - expected,
                        name + " one grenade, one sound and one charge");
                check(!sprintDuringRecoil, name + " stays raised through the start of recoil");
                int duration = Math.round(TimelessAPI.getCommonGunIndex(gun.getGunId(stack))
                        .orElseThrow().getGunData().getSprintTime() * 1000);
                check(shotDelay >= duration && shotDelay < 1000, name + " delay " + shotDelay);
                check(gun.getCurrentAmmoCount(stack) == rifleAmmoBeforeArc, name + " rifle ammo unchanged");
                checkShotDirection(name);
                check(player.isSprinting(), name + " held sprint resumes");
                runForward(client, false);
                System.out.println("UNDERBARREL PASS " + name + " sprint, raise, follow aim, fire once and resume");
                if (step == 10) {
                    selectSlot(client, 1);
                    next(35);
                } else {
                    client.setScreen(new GunRefitScreen());
                    next(8);
                }
            }
            case 13 -> {
                check(player.isSprinting() && remaining > .15f, "sprinting for cancellation");
                fireLauncher();
                selectSlot(client, 2);
                runForward(client, false);
                next(32);
            }
        }
    }

    private void familyTick(Minecraft client, ItemStack stack, boolean loaded, int reserve) {
        int slot = step / 12;
        var mount = RIFLES.get(slot);
        boolean scoped = slot == RIFLES.size() - 1;
        String id = mount.gunId.getPath() + (scoped ? "-hamr" : "");
        switch (step % 12) {
            case 0 -> {
                if (Underbarrel.mount(stack) != mount) return;
                check(!loaded && reserve == GRENADES - slot, id + " separate charge");
                check(!UnderbarrelSight.selected(), id + " resets selection on change");
                next(slot == 0 ? 85 : 31);
            }
            case 1 -> {
                client.getToasts().clear();
                client.gui.getChat().clearMessages(false);
                screenshot(client, id + "-hip.png");
                aim(client, true);
                next(24);
            }
            case 2 -> cycle(client, id + "-primary", false, scoped ? 3.25f : 1.33f);
            case 3 -> {
                if (scoped) cycle(client, id + "-dot", false, 1.25f);
                else next(3);
            }
            case 4 -> {
                if (!sight(client, id + "-ladder", true, 1.33f)) return;
                handBefore = handFrames;
                reloadRequested = serverTicks;
                boolean partial = mount == Mount.MK18;
                rifleAmmoBeforeArc = IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack);
                check(takesPlainReload() == !partial, id + " reload priority with current magazine");
                check(!UnderbarrelClient.takesReloadKey(new InputEvent.Key(GLFW.GLFW_KEY_R, 0,
                        GLFW.GLFW_PRESS, GLFW.GLFW_MOD_CONTROL)), id + " other modifiers pass through");
                key(GLFW.GLFW_KEY_R, partial ? GLFW.GLFW_MOD_SHIFT : 0);
                next(12);
            }
            case 5 -> {
                screenshot(client, id + "-open.png");
                next(10);
            }
            case 6 -> {
                screenshot(client, id + "-round.png");
                check(!loaded && reserve == GRENADES - slot, id + " pending");
                next(5);
            }
            case 7 -> {
                screenshot(client, id + "-insert.png");
                next(12);
            }
            case 8 -> {
                screenshot(client, id + "-close.png");
                next(38);
            }
            case 9 -> {
                if (!loaded && serverTicks - reloadRequested < Underbarrel.RELOAD_TICKS + 35) return;
                check(loaded && reserve == GRENADES - slot - 1, id + " one grenade spent");
                check(handFrames > handBefore, id + " native round drawn in hand");
                if (!sight(client, id + "-loaded", true, 1.33f)) return;
                check(!takesPlainReload(), id + " charged launcher leaves R to TaCZ");
                check(IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack) == rifleAmmoBeforeArc,
                        id + " charging leaves rifle rounds alone");
                // Include changes after the last vanilla movement update, in both directions.
                if (slot == 2 || slot == 3 || slot == 4) {
                    client.player.setYRot(slot == 2 ? -16.26f : slot == 3 ? 16.26f : 0f);
                    client.player.setXRot(slot == 3 ? -9f : -6f);
                }
                requestedDirection = client.player.getLookAngle();
                receivedVelocity = null;
                fireLauncher();
                next(32);
            }
            case 10 -> {
                check(!loaded && shots == slot + 1 && fireSounds == slot + 1 && reloadSounds == slot + 1,
                        id + " native projectile and sounds");
                if (scoped) check(reserve == 0 && !takesPlainReload(), id + " no spare grenades leaves R to TaCZ");
                check(IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack) == rifleAmmoBeforeArc,
                        id + " rifle magazine unchanged");
                checkShotDirection(id);
                cycle(client, id + "-fired", true, 1.33f);
            }
            case 11 -> {
                if (!sight(client, id + "-return", false, scoped ? 3.25f : 1.33f)) return;
                aim(client, false);
                System.out.println("UNDERBARREL PASS " + id + " " + mount.launcher + " sights, reload and shot");
                if (scoped) {
                    client.setScreen(new GunRefitScreen());
                    next(8);
                } else {
                    selectSlot(client, slot + 1);
                    next(10);
                }
            }
        }
    }

    private static boolean takesPlainReload() {
        return UnderbarrelClient.takesReloadKey(new InputEvent.Key(ReloadKey.RELOAD_KEY.getKey().getValue(),
                0, GLFW.GLFW_PRESS, 0));
    }

    private void checkShotDirection(String id) {
        check(receivedVelocity != null && clientProjectile.getId() == projectile.getId(), id + " same grenade");
        double server = driftAt50(launchVelocity);
        double client = driftAt50(receivedVelocity);
        System.out.printf(java.util.Locale.ROOT, "UB_FLIGHT %s requested=%s server=%s launch=%s received=%s "
                + "lateral50=%.7f client50=%.7f%n", id, requestedDirection, serverDirection,
                launchVelocity, receivedVelocity, server, client);
        check(requestedDirection.distanceTo(serverDirection) < .00001, id + " server uses latest view");
        check(requestedDirection.normalize().distanceTo(launchVelocity.normalize()) < .00001,
                id + " no spread in yaw or pitch");
        check(Math.abs(server) < .001 && Math.abs(client) < .005, id + " launch direction on both sides");
    }

    private double driftAt50(Vec3 velocity) {
        double forward = requestedDirection.x * velocity.x + requestedDirection.z * velocity.z;
        check(forward > 0, "grenade moves forward");
        return 50 * (requestedDirection.z * velocity.x - requestedDirection.x * velocity.z) / forward;
    }

    public static void drewGrenade(boolean flying) {
        if (flying) flightDrawn = true;
        else handDrawn = true;
    }

    private void afterFrame(RenderFrameEvent.Post event) {
        var client = Minecraft.getInstance();
        if (client.player == null || !ready || !FAMILY && !SPRINT && (step < 2 || step > 7) && (step < 11 || step > 22)
                && (step < 41 || step > 45) && (step < 52 || step > 55)) {
            handDrawn = flightDrawn = false;
            return;
        }
        if (handDrawn && ++handFrames == 26) screenshot(client, "underbarrel-load.png");
        if (flightDrawn) {
            flightFrames++;
            if (clientProjectile != null && !clientProjectile.isRemoved()) {
                double distanceSquared = clientProjectile.distanceToSqr(client.player);
                if (step == 7 && !capturedFlight && distanceSquared > 81) {
                    screenshot(client, "underbarrel-flight.png");
                    capturedFlight = true;
                } else if (step == 14 && !capturedArc && distanceSquared > 40 * 40) {
                    screenshot(client, "underbarrel-arc.png");
                    capturedArc = true;
                }
            }
        }
        long now = System.nanoTime();
        if (CAPTURE && (SPRINT ? (step >= 2 && step <= 5 || step >= 7 && step <= 10 || step >= 15 && step <= 17)
                && now - lastFrame >= 12_000_000L
                : FAMILY ? step > 0 && step < RIFLES.size() * 12 && now - lastFrame >= 24_000_000L
                : flightDrawn || now - lastFrame >= 12_000_000L)) {
            if (frames == 0) recordStart = now;
            lastFrame = now;
            int frame = frames++;
            System.out.printf("GP_FRAME %04d %d %d %d %s %s%n", frame, (now - recordStart) / 1000000,
                    step, wait, handDrawn, flightDrawn);
            screenshot(client, Path.of("frames", "frame-%04d.png".formatted(frame)));
        }
        handDrawn = false;
        flightDrawn = false;
    }

    private void next(int ticks) {
        step++;
        wait = ticks;
    }

    static void aim(Minecraft client, boolean value) {
        AimKey.setControllerAimDown(value);
        IClientPlayerGunOperator.fromLocalPlayer(client.player).aim(value);
    }

    private void cycle(Minecraft client, String name, boolean launcher, float zoom) {
        if (!sight(client, name, launcher, zoom)) return;
        zoomKey();
        next(18);
    }

    private boolean sight(Minecraft client, String name, boolean launcher, float zoom) {
        var stack = client.player.getMainHandItem();
        float actual = UnderbarrelSight.zoom(IGun.getIGunOrNull(stack).getAimingZoom(stack));
        // TaCZ Additions gradually approaches the server-selected zoom. Give it up to 30
        // extra ticks, then run all assertions even if the scope has not settled.
        if (wait > -30 && Math.abs(zoom - actual) > .0005f) return false;
        screenshot(client, "aim-" + name + ".png");
        float aim = IClientPlayerGunOperator.fromLocalPlayer(client.player).getClientAimingProgress(1);
        System.out.printf("GP_SIGHT %s aim=%.3f launcher=%.3f zoom=%.2f%n", name, aim, UnderbarrelSight.blend(), actual);
        check(aim > .99f && launcher == UnderbarrelSight.selected() && Math.abs(zoom - actual) < .02f,
                "expected " + name + " zoom " + zoom);
        check(Math.abs(UnderbarrelSight.openAmount() - (launcher ? 1f : 0f)) < .01f,
                name + " folding sight follows ADS");
        var type = Underbarrel.mount(stack).launcher;
        var leaf = UnderbarrelSight.ladder(type);
        check(leaf != null && Math.abs(leaf.xRot) > 1f, name + " shared attachment stays folded after rendering");
        var model = UnderbarrelSight.model(type);
        var marks = model.getNode(type.id.getPath() + "_scale_illuminated");
        check(marks != null && marks.illuminated && marks.getParent() == leaf, name + " luminous scale on folding sight");
        if (type == Launcher.M203) {
            check(model.getNode("m203_slide").z == 0, name + " shared M203 sleeve restored after render");
        }
        double base = client.options.fov().get();
        double nativeFov = MathUtil.magnificationToFov(IGun.getIGunOrNull(stack).getAimingZoom(stack), base);
        double expectedFov = MathUtil.magnificationToFov(zoom, base);
        double sensitivity = UnderbarrelSight.sensitivityFov(nativeFov, base);
        check(Math.abs(sensitivity - expectedFov) < .1, name + " sensitivity " + sensitivity + " expected "
                + expectedFov + " native " + nativeFov + " actual zoom " + actual);
        if (launcher) check(UnderbarrelSight.modelFov(30) == 40, name + " gun model FOV");
        return true;
    }

    private static boolean scrollZoom() {
        return NeoForge.EVENT_BUS.post(new InputEvent.MouseScrollingEvent(0, -1, false, true, false, 0, 0))
                .isCanceled();
    }

    static void zoomKey() {
        var binding = ZoomKey.ZOOM_KEY.getKey();
        if (binding.getType() == InputConstants.Type.MOUSE) {
            NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Post(binding.getValue(), GLFW.GLFW_PRESS, 0));
        } else {
            key(binding.getValue(), 0);
        }
    }

    static void key(int key, int modifiers) {
        withInputFocus(() -> {
            NeoForge.EVENT_BUS.post(new InputEvent.Key(key, 0, GLFW.GLFW_PRESS, modifiers));
            NeoForge.EVENT_BUS.post(new InputEvent.Key(key, 0, GLFW.GLFW_RELEASE, modifiers));
        });
    }

    static void fireLauncher() {
        withInputFocus(() -> {
            int button = GLFW.GLFW_MOUSE_BUTTON_LEFT;
            int mods = GLFW.GLFW_MOD_ALT;
            if (Minecraft.getInstance().options.keySprint.isDown()) mods |= GLFW.GLFW_MOD_CONTROL;
            var down = new InputEvent.MouseButton.Pre(button, GLFW.GLFW_PRESS, mods);
            var up = new InputEvent.MouseButton.Pre(button, GLFW.GLFW_RELEASE, mods);
            check(NeoForge.EVENT_BUS.post(down).isCanceled(), "Alt + left click consumed by launcher");
            check(!NeoForge.EVENT_BUS.post(up).isCanceled(), "mouse release passes through");
        });
    }

    private static void withInputFocus(Runnable input) {
        // A hidden window cannot reliably capture the OS cursor. Simulate only its in-game
        // focus flag during the test input, leaving the real mouse and the bindings untouched.
        var mouse = Minecraft.getInstance().mouseHandler;
        var access = (MouseGrabAccessor) mouse;
        boolean grabbed = mouse.isMouseGrabbed();
        try {
            if (!grabbed) access.svoTest$setMouseGrabbed(true);
            check(InputExtraCheck.isInGame(), "synthetic input has game focus");
            input.run();
        } finally {
            if (!grabbed) access.svoTest$setMouseGrabbed(false);
        }
    }

    static void selectSlot(Minecraft client, int slot) {
        client.player.getInventory().selected = slot;
        client.getConnection().send(new ServerboundSetCarriedItemPacket(slot));
    }

    private void screenshot(Minecraft client, String filename) {
        screenshot(client, Path.of(filename));
    }

    private void screenshot(Minecraft client, Path path) {
        // Reading the frame needs the render context. PNG compression must not stall the next frame.
        var image = Screenshot.takeScreenshot(client.getMainRenderTarget());
        writes.add(CompletableFuture.runAsync(() -> {
            try (image) {
                image.writeToFile(path);
            } catch (IOException error) {
                throw new IllegalStateException("Could not save " + path, error);
            }
        }));
    }

    static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError("UNDERBARREL FAIL " + detail);
    }
}

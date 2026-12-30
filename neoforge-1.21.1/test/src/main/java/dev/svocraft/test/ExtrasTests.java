package dev.svocraft.test;

import com.tacz.guns.block.TargetBlock;
import com.tacz.guns.block.entity.TargetBlockEntity;
import com.tacz.guns.client.gameplay.*;
import com.tacz.guns.entity.shooter.LivingEntityCrawl;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.init.ModBlocks;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import dev.svocraft.test.mixin.AimProbe;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@Mod(value = "svotestextras", dist = net.neoforged.api.distmarker.Dist.CLIENT)
public final class ExtrasTests {
    private volatile boolean starting;
    private int clientTicks;
    private volatile int serverTicks;
    private float targetVolume;
    private boolean capture;
    private BlockPos target;

    public ExtrasTests() {
        if (Boolean.getBoolean("svo.underbarrel.test") || Boolean.getBoolean("svo.underbarrel.play")) {
            UnderbarrelTest.register(Boolean.getBoolean("svo.underbarrel.play"));
            return;
        }
        if (!Boolean.getBoolean("svo.extras.test")) return;
        if (CrouchProbe.TEST) CrouchProbe.init();
        if (Boolean.getBoolean("svo.tracers.test")) TracerTest.register();
        if (Boolean.getBoolean("svo.prone.test")) ProneTest.register();
        if (PronePlay.ENABLED) PronePlay.register();
        NeoForge.EVENT_BUS.addListener(this::client);
        NeoForge.EVENT_BUS.addListener(this::server);
        NeoForge.EVENT_BUS.addListener(this::volume);
        if (Boolean.getBoolean("svo.arsenal.test")) ArsenalTest.register();
        if (Boolean.getBoolean("svo.glass.capture")) GlassRange.register();
    }

    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError("EXTRAS FAIL " + message);
    }

    private void client(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        if (!client.isDemo()) return;
        if (!starting && client.screen instanceof TitleScreen && client.getOverlay() == null) {
            starting = true;
            if (Boolean.getBoolean("svo.prone.test") || Boolean.getBoolean("svo.prone.observer"))
                org.lwjgl.glfw.GLFW.glfwHideWindow(client.getWindow().getWindow());
            String name = (PronePlay.ENABLED ? "Colliders-" : "ExtrasTest-") + System.currentTimeMillis();
            System.out.println("EXTRAS DEMO starting " + name);
            client.createWorldOpenFlows().createFreshLevel(name, MinecraftServer.DEMO_SETTINGS,
                    new WorldOptions(42L, false, false),
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                            .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), client.screen);
            return;
        }
        if (!starting || !client.hasSingleplayerServer() || client.player == null || client.level == null) return;
        if (client.screen != null && client.screen.getClass().getSimpleName().equals("DemoIntroScreen")) {
            client.setScreen(null);
        }
        if (PronePlay.ENABLED) {
            PronePlay.client(client);
            return;
        }
        if (serverTicks < 10 || client.screen != null || client.getOverlay() != null) return;
        int tick = ++clientTicks;
        if (CrouchProbe.TEST) { CrouchProbe.client(client, tick); return; }
        if (Boolean.getBoolean("svo.tracers.test")) {
            TracerTest.client(client, tick);
            return;
        }
        if (Boolean.getBoolean("svo.prone.test")) {
            ProneTest.client(client, tick);
            return;
        }
        if (Boolean.getBoolean("svo.glass.test")) {
            if (Boolean.getBoolean("svo.glass.capture")) GlassRange.client(client);
            else if (serverTicks >= 32) client.stop();
            return;
        }
        if (tick == 20) clientChecks(client.player);
        SoundTest.tick(client, tick);
        if (tick == 45) FeedbackTest.run(client);
        ImpactTest.tick(client, tick);
        if (tick == 110) BoltClientTest.run(client.player);
        if (tick == 120 && Boolean.getBoolean("svo.prone.observer")) ProneTest.checkObserver(client);
        if (tick >= 160 && serverTicks >= 220) {
            if (Boolean.getBoolean("svo.arsenal.test") && !ArsenalTest.client(client)) return;
            System.out.println("EXTRAS DONE client=" + tick + " server=" + serverTicks);
            client.stop();
        }
    }

    private static void clientChecks(LocalPlayer p) {
        var config = TaczExtrasConfig.COMMON;
        check(config.crawlCooldownTicks.get() == 4 && config.crawlFallDistance.get() == .75, "crawl defaults");
        var crawl = new LocalPlayerCrawl(p);
        p.setOnGround(false);
        crawl.crawl(true);
        check(!crawl.isCrawling(), "started in midair");
        p.setOnGround(true);
        crawl.crawl(true);
        check(crawl.isCrawling(), "unarmed crawl");
        p.setOnGround(false);
        p.fallDistance = .75f;
        crawl.tickCrawl();
        check(crawl.isCrawling(), "client edge");
        p.fallDistance = .751f;
        crawl.tickCrawl();
        check(!crawl.isCrawling(), "client fall");
        p.fallDistance = 0;
        p.setOnGround(true);
        crawl.tickCrawl();
        crawl.crawl(true);
        check(!crawl.isCrawling(), "cooldown under 4");
        crawl.tickCrawl();
        crawl.crawl(true);
        check(crawl.isCrawling(), "cooldown over 4");
        p.setJumping(true);
        crawl.tickCrawl();
        p.setJumping(false);
        check(!crawl.isCrawling(), "jump cancellation");
        System.out.println("EXTRAS PASS crawl-client");
        var data = new LocalPlayerDataHolder(p);
        var aim = (AimProbe)(Object)new LocalPlayerAim(data, p);
        GunData gun = new GunData();
        data.clientReloadStarting = true;
        var opt = TaczExtrasConfig.CLIENT.reloadCancelsAim;
        check(!opt.get() && aim.testReload(gun) == gun.isForceAimExitOnReload(), "default ADS behaviour");
        opt.set(true);
        try {
            check(aim.testReload(gun), "forced ADS exit");
            data.clientReloadStarting = false;
            check(!aim.testReload(gun), "ADS blocked without reload");
        } finally { opt.set(false); }
        System.out.println("EXTRAS PASS aim");
    }

    private void volume(PlayLevelSoundEvent.AtPosition event) {
        if (capture && !event.getLevel().isClientSide) targetVolume = event.getOriginalVolume();
    }

    private void server(PlayerTickEvent.Post event) {
        if (!starting || !(event.getEntity() instanceof ServerPlayer p) || p.server.isDedicatedServer()
                || !p.getGameProfile().getName().equals("SvoPackDemo")) return;
        int tick = ++serverTicks;
        if (tick == 1) p.connection.teleport(.5, -60, .5, 0, 0);
        if (CrouchProbe.TEST) { CrouchProbe.server(p, tick); return; }
        if (PronePlay.ENABLED) {
            PronePlay.server(p, tick);
            return;
        }
        if (Boolean.getBoolean("svo.tracers.test")) {
            TracerTest.server(p, tick);
            return;
        }
        if (Boolean.getBoolean("svo.prone.test")) {
            ProneTest.server(p, tick);
            return;
        }
        if (Boolean.getBoolean("svo.glass.test")) {
            if (tick == 20) GlassTest.run(p);
            if (Boolean.getBoolean("svo.glass.capture")) GlassRange.server(p, tick);
            return;
        }
        if (tick == 15) serverChecks(p);
        if (tick == 120) {
            check(p.serverLevel().getBlockState(target).getValue(TargetBlock.STAND), "target reset");
            System.out.println("EXTRAS PASS target reset");
        }
        BoltTest.tick(p, tick);
    }

    private void serverChecks(ServerPlayer p) {
        var tag = TagKey.create(Registries.BLOCK, ResourceLocation.parse("tacz:bullet_ignore"));
        for (var b : new net.minecraft.world.level.block.Block[] {Blocks.CHAIN, Blocks.IRON_BARS, Blocks.LADDER,
                Blocks.POWDER_SNOW, Blocks.SCAFFOLDING, Blocks.OAK_HANGING_SIGN, Blocks.STONE_BUTTON, Blocks.OAK_DOOR,
                Blocks.OAK_FENCE, Blocks.OAK_FENCE_GATE, Blocks.OAK_LEAVES, Blocks.STONE_PRESSURE_PLATE,
                Blocks.RAIL, Blocks.OAK_SIGN, Blocks.OAK_TRAPDOOR}) {
            check(b.defaultBlockState().is(tag), "missing bullet tag for " + b);
        }
        check(!Blocks.STONE.defaultBlockState().is(tag), "stone bullet tag");
        System.out.println("EXTRAS PASS bullet_ignore");
        var lane = p.serverLevel();
        BlockPos front = new BlockPos(-2, -59, 2);
        BlockPos stop = front.south(2);
        lane.setBlock(stop, Blocks.STONE.defaultBlockState(), 2);
        for (var b : new net.minecraft.world.level.block.Block[]{Blocks.OAK_DOOR, Blocks.OAK_TRAPDOOR,
                Blocks.IRON_BARS, Blocks.OAK_FENCE, Blocks.CHAIN, Blocks.OAK_LEAVES, Blocks.STONE}) {
            lane.setBlock(front, b.defaultBlockState(), 2);
            Vec3 from = Vec3.atCenterOf(front.north()).add(0, b == Blocks.OAK_TRAPDOOR ? -.42 : 0, 0);
            var ray = new net.minecraft.world.level.ClipContext(from, from.add(0,0,4),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, p);
            check(lane.clip(ray).getBlockPos().equals(front), "missing vanilla obstacle " + b);
            var hit = com.tacz.guns.util.block.BlockRayTrace.rayTraceBlocks(lane, ray);
            check(hit.getBlockPos().equals(b == Blocks.STONE ? front : stop), "TaCZ obstacle " + b);
        }
        System.out.println("EXTRAS PASS bullet ray trace");
        var data = new ShooterDataHolder();
        var crawl = new LivingEntityCrawl(p, data);
        p.setOnGround(false);
        crawl.crawl(true);
        check(!data.isCrawling, "server midair");
        p.setOnGround(true);
        crawl.crawl(true);
        check(data.isCrawling, "server unarmed");
        p.setOnGround(false);
        p.fallDistance = .75f;
        crawl.tickCrawling();
        check(data.isCrawling, "server edge");
        p.fallDistance = .751f;
        crawl.tickCrawling();
        check(!data.isCrawling, "server fall");
        p.setOnGround(true);
        p.fallDistance = 0;
        System.out.println("EXTRAS PASS crawl-server");
        var level = p.serverLevel();
        target = new BlockPos(2, -60, 2);
        var base = ModBlocks.TARGET.get().defaultBlockState().setValue(TargetBlock.STAND, true);
        level.setBlock(target, base.setValue(TargetBlock.HALF, DoubleBlockHalf.LOWER), 2);
        level.setBlock(target.above(), base.setValue(TargetBlock.HALF, DoubleBlockHalf.UPPER), 2);
        var block = (TargetBlockEntity) level.getBlockEntity(target);
        var hit = new BlockHitResult(Vec3.atCenterOf(target.above()), Direction.SOUTH, target.above(), false);
        capture = true;
        block.hit(level, level.getBlockState(target.above()), hit, true);
        capture = false;
        check(!level.getBlockState(target).getValue(TargetBlock.STAND), "fold target");
        check(targetVolume == 2f, "target hit volume " + targetVolume);
        System.out.println("EXTRAS PASS target hit volume=" + targetVolume);
    }
}

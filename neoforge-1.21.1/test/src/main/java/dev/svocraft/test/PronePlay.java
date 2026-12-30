package dev.svocraft.test;

import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import team.creative.playerrevive.server.PlayerReviveServer;

/** Hands-on, offline test range. Never included in the game mod. */
public final class PronePlay {
    public static final boolean ENABLED = Boolean.getBoolean("svo.prone.play");
    public static int view;
    private static volatile boolean ready, changeWound;
    private static boolean entered, logged, f6, f7;

    static void register() {
        NeoForge.EVENT_BUS.addListener(PronePlay::render);
    }

    private static void render(RenderPlayerEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!entered || event.getEntity() != mc.player || !mc.getEntityRenderDispatcher().shouldRenderHitBoxes()
                || mc.showOnlyReducedInfo()) return;
        if (!logged && PlayerBody.forHits(event.getEntity()) != null) {
            logged = true;
            System.out.println("COLLIDERS PLAY render event hitboxes=true parts=" + PlayerBody.forHits(event.getEntity()).boxes().size());
        }
    }

    static void client(Minecraft mc) {
        if (!ready || mc.player == null || mc.getOverlay() != null) return;
        if (!entered) {
            if (mc.screen != null) return;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.getWindow().setTitle("SvoCraft  |  Только пули  |  F3+B");
            mc.getEntityRenderDispatcher().setRenderHitBoxes(true);
            entered = true;
            mc.player.displayClientMessage(Component.literal("Только пули  •  C — лечь   F6 — ракурс   F7 — ранение / подъём   F3+B — контуры"), false);
            System.out.println("COLLIDERS PLAY ready, third person, controls released");
        }
        if (!mc.isWindowActive()) return;
        long win = mc.getWindow().getWindow();
        boolean v = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_F6) == GLFW.GLFW_PRESS;
        boolean w = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_F7) == GLFW.GLFW_PRESS;
        if (v && !f6) {
            view = (view + 1) % 3;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.player.displayClientMessage(Component.literal(switch (view) {
                case 1 -> "Вид сбоку"; case 2 -> "Вид сверху"; default -> "Обычная камера";
            }), true);
        }
        if (w && !f7) changeWound = true;
        f6 = v;
        f7 = w;
    }

    static void server(ServerPlayer p, int tick) {
        var world = p.serverLevel();
        if (tick == 8) {
            team.creative.playerrevive.PlayerRevive.CONFIG.bleedInSingleplayer = true;
            p.server.setDifficulty(Difficulty.PEACEFUL, true);
            world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, p.server);
            world.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, p.server);
            world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, p.server);
            world.setDayTime(6000);
            world.setWeatherParameters(120000, 0, false, false);
            // 1 m grid, small L-shaped cover, passage, 1x1 tunnel, snow and a slab.
            for (int x = -10; x <= 10; x++) for (int z = -6; z <= 18; z++) {
                boolean stripe = Math.abs(x) == 10 || z == 18 || z == -6;
                var floor = stripe ? Blocks.YELLOW_TERRACOTTA : ((x+z)&1) == 0 ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE;
                world.setBlock(new BlockPos(x,-61,z), floor.defaultBlockState(), 2);
            }
            for (int y = -60; y <= -59; y++) {
                for (int x = 1; x <= 7; x++) world.setBlock(new BlockPos(x,y,6), Blocks.BRICKS.defaultBlockState(), 2);
                for (int z = 2; z < 6; z++) world.setBlock(new BlockPos(7,y,z), Blocks.BRICKS.defaultBlockState(), 2);
                for (int z = 4; z <= 11; z++) for (int x : new int[]{-6,-4})
                    world.setBlock(new BlockPos(x,y,z), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            }
            for (int z = 8; z <= 11; z++) world.setBlock(new BlockPos(-5,-59,z), Blocks.GLASS.defaultBlockState(), 2);
            for (int x = -2; x <= 2; x++) {
                world.setBlock(new BlockPos(x,-60,10), Blocks.STONE_SLAB.defaultBlockState(), 2);
                world.setBlock(new BlockPos(x,-60,14), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,4), 2);
            }
            var inventory = p.getInventory();
            inventory.setItem(0, ItemStack.EMPTY);
            inventory.setItem(1, GunItemBuilder.create().setId(ResourceLocation.parse("tacz:ak74m"))
                    .setFireMode(FireMode.AUTO).setAmmoCount(30).build(p.registryAccess()));
            inventory.setItem(2, GunItemBuilder.create().setId(ResourceLocation.parse("tacz:glock_17"))
                    .setFireMode(FireMode.SEMI).setAmmoCount(17).build(p.registryAccess()));
            inventory.setItem(3, new ItemStack(com.atsuishio.superbwarfare.init.ModItems.AK_47.get()));
            inventory.selected = 0;
            inventory.setChanged();
            p.inventoryMenu.broadcastChanges();
            p.connection.teleport(.5, -60, .5, 0, 9);
            ready = true;
            System.out.println("COLLIDERS PLAY range ready standing=" + PlayerBody.standingEnabled() + " prone=" + PlayerBody.proneEnabled());
        }
        if (changeWound) {
            changeWound = false;
            if (PlayerReviveServer.isBleeding(p)) {
                PlayerReviveServer.revive(p);
                p.setHealth(p.getMaxHealth());
            } else if (p.isAlive()) {
                PlayerReviveServer.startBleeding(p, p.damageSources().generic());
            }
        }
    }
}

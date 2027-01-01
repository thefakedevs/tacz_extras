package io.github.thefakedevs.taczextras.client;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.platform.InputConstants;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.gameplay.LocalPlayerSprint;
import com.tacz.guns.client.input.ReloadKey;
import com.tacz.guns.client.input.ShootKey;
import com.tacz.guns.util.AttachmentDataUtils;
import com.tacz.guns.util.InputExtraCheck;
import com.tacz.guns.util.time.GunTime;
import io.github.thefakedevs.taczextras.TaczExtras;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel;
import io.github.thefakedevs.taczextras.network.UnderbarrelAction;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = TaczExtras.MOD_ID, value = Dist.CLIENT)
public final class UnderbarrelClient {
    private static final KeyMapping EXTRA_SHOT = new KeyMapping("key.tacz_extras.underbarrel",
            KeyConflictContext.IN_GAME, KeyModifier.ALT, InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_LEFT, "key.categories.tacz_extras");
    private static final KeyMapping EXTRA_RELOAD = new KeyMapping("key.tacz_extras.underbarrel.reload",
            KeyConflictContext.IN_GAME, KeyModifier.SHIFT, InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R, "key.categories.tacz_extras");
    private static final int SHOT_TIMEOUT_MS = 1000;
    private static final int RECOIL_HOLD_MS = 150;
    private static SprintShot sprintShot;

    private static final class SprintShot {
        final LocalPlayer player;
        final ItemStack rifle;
        final int slot;
        final long started = GunTime.nowMillis();
        final long readyAt;
        long releaseAt = started + SHOT_TIMEOUT_MS;
        boolean sent;

        SprintShot(LocalPlayer player) {
            this.player = player;
            rifle = player.getMainHandItem();
            slot = player.getInventory().selected;
            // A new sprint can precede its first sync. If the gun is already coming back
            // up when the player taps fire, wait only for the remaining TaCZ recovery.
            int duration = player.isSprinting() ? TimelessAPI.getCommonGunIndex(IGun.getIGunOrNull(rifle).getGunId(rifle))
                    .map(index -> Math.round(index.getGunData().getSprintTime() * 1000)).orElse(0) : 0;
            readyAt = started + duration;
        }

        boolean valid(LocalPlayer current, long now) {
            if (current != player || now < started || now >= releaseAt || player.getInventory().selected != slot
                    || !InputExtraCheck.isInGame() || !canSend() || !Underbarrel.canOperate(player)) return false;
            // The server replaces the stack when it clears the charge after firing.
            if (sent) return Underbarrel.mount(player.getMainHandItem()) == Underbarrel.mount(rifle);
            return player.getMainHandItem() == rifle && Underbarrel.loaded(player.registryAccess(), rifle);
        }
    }

    private UnderbarrelClient() {}

    @SubscribeEvent
    public static void registerKey(RegisterKeyMappingsEvent event) {
        event.register(EXTRA_SHOT);
        event.register(EXTRA_RELOAD);
    }

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        handle(InputConstants.getKey(event.getKey(), event.getScanCode()), event.getModifiers());
    }

    @SubscribeEvent
    public static void onMouse(InputEvent.MouseButton.Pre event) {
        if (event.getAction() == GLFW.GLFW_PRESS
                && handle(InputConstants.Type.MOUSE.getOrCreate(event.getButton()), event.getModifiers())) {
            event.setCanceled(true);
        }
    }

    public static boolean takesReloadKey(InputEvent.Key event) {
        return event.getAction() == GLFW.GLFW_PRESS
                && wantsReload(InputConstants.getKey(event.getKey(), event.getScanCode()), event.getModifiers());
    }

    /** SBW lets some passengers use a personal rifle. Check the current seat, not the vehicle type. */
    public static boolean vehicleBlocksRifle() {
        var player = Minecraft.getInstance().player;
        return player != null && player.getVehicle() instanceof VehicleEntity vehicle && vehicle.banHand(player);
    }

    private static boolean wantsReload(InputConstants.Key key, int modifiers) {
        if (matches(EXTRA_RELOAD, key, modifiers)) return canSend();
        // Leave other TaCZ shortcuts (especially unload) alone. Follow the player's reload binding.
        int shortcuts = GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER;
        if ((modifiers & shortcuts) != 0 || !ReloadKey.RELOAD_KEY.isActiveAndMatches(key) || !canSend()) return false;
        var player = Minecraft.getInstance().player;
        var stack = player.getMainHandItem();
        if (Underbarrel.loaded(player.registryAccess(), stack) || Underbarrel.reserve(player.getInventory()) == 0) {
            return false;
        }
        var gun = IGun.getIGunOrNull(stack);
        var index = TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).orElse(null);
        if (index == null) return false;
        int capacity = AttachmentDataUtils.getAmmoCountWithAttachment(stack, index.getGunData());
        // A fresh magazine can already have fed its first round into the chamber (29 + 1).
        int rounds = gun.getCurrentAmmoCount(stack) + (gun.hasBulletInBarrel(stack) ? 1 : 0);
        return capacity > 0 && rounds >= capacity;
    }

    private static boolean canSend() {
        var client = Minecraft.getInstance();
        var player = client.player;
        return Underbarrel.onFoot(player) && client.screen == null && client.getOverlay() == null
                && client.getConnection() != null && client.getConnection().hasChannel(UnderbarrelAction.TYPE)
                && Underbarrel.installed(player.getMainHandItem());
    }

    private static boolean handle(InputConstants.Key key, int modifiers) {
        boolean reload = wantsReload(key, modifiers);
        boolean extraShot = !reload && matches(EXTRA_SHOT, key, modifiers) && canSend();
        // A second Alt-click while raising the rifle shares the primary fire button.
        // Only a primary shot or reload should cancel the pending launcher shot.
        if (sprintShot != null && !extraShot && (reload || ReloadKey.RELOAD_KEY.isActiveAndMatches(key)
                || ShootKey.SHOOT_KEY.isActiveAndMatches(key))) sprintShot = null;
        if (!reload && !extraShot) return false;
        var player = Minecraft.getInstance().player;
        var stack = player.getMainHandItem();
        if (reload) {
            PacketDistributor.sendToServer(new UnderbarrelAction(true, player.getInventory().selected));
        } else if (sprintShot == null && Underbarrel.loaded(player.registryAccess(), stack)
                && Underbarrel.canOperate(player)) {
            if (Underbarrel.sprintBlocksShot(player)) {
                sprintShot = new SprintShot(player);
                player.setSprinting(false);
            } else {
                fire(player);
            }
        }
        return true;
    }

    @SubscribeEvent
    public static void beforeTick(ClientTickEvent.Pre event) {
        var shot = sprintShot;
        if (shot == null) return;
        var player = Minecraft.getInstance().player;
        long now = GunTime.nowMillis();
        if (!shot.valid(player, now)) {
            sprintShot = null;
            return;
        }

        // TaCZ applies this during LocalPlayer.tick/aiStep and resets it in ShootKey.autoShoot
        // at the end of each tick. Holding sprint must not restart the run animation mid-raise.
        LocalPlayerSprint.stopSprint = true;
        if (shot.sent || now < shot.readyAt || Underbarrel.sprintBlocksShot(player)) return;
        shot.sent = true;
        fire(player);
    }

    static void confirmFire(LocalPlayer player) {
        var shot = sprintShot;
        if (shot != null && shot.sent && player == shot.player && player.getInventory().selected == shot.slot) {
            // Keep the gun raised through the kick, even if the fire confirmation took a few ticks.
            shot.releaseAt = GunTime.nowMillis() + RECOIL_HOLD_MS;
        }
    }

    private static void fire(LocalPlayer player) {
        // Sample the view at release, including turns made while bringing the rifle up.
        player.connection.send(new ServerboundMovePlayerPacket.Rot(
                player.getYRot(), player.getXRot(), player.onGround()));
        PacketDistributor.sendToServer(new UnderbarrelAction(false, player.getInventory().selected));
    }

    private static boolean matches(KeyMapping binding, InputConstants.Key key, int modifiers) {
        if (binding.isUnbound() || !binding.getKey().equals(key)) return false;
        return switch (binding.getKeyModifier()) {
            case SHIFT -> (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
            case CONTROL -> (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
            case ALT -> (modifiers & GLFW.GLFW_MOD_ALT) != 0;
            case NONE -> true;
        };
    }

    public static void drawHud(GuiGraphics gui, Font font, int x, int y) {
        var player = Minecraft.getInstance().player;
        if (!Underbarrel.onFoot(player)) return;
        var mount = Underbarrel.mount(player.getMainHandItem());
        if (mount == null) return;
        boolean loaded = Underbarrel.loaded(player.registryAccess(), player.getMainHandItem());
        int total = Math.min(9_999, Underbarrel.reserve(player.getInventory()) + (loaded ? 1 : 0));
        String digits = Integer.toString(total);

        gui.fill(x + 2, y, x + 4, y + 1, 0xFFE9E9E9);
        gui.fill(x + 1, y + 1, x + 5, y + 5, 0xFFE9E9E9);
        gui.fill(x + 1, y + 5, x + 5, y + 6, 0xFFBDBDBD);
        gui.fill(x + 1, y + 6, x + 5, y + 8, 0xFFE9E9E9);
        gui.drawString(font, Component.translatable(mount.launcher.nameKey), x + 10, y, 0xFFEDEDED, false);
        gui.drawString(font, loaded ? "1" : "0", x + 43, y, 0xFFFFFFFF, false);
        gui.drawString(font, "0000".substring(digits.length()) + digits, x + 59, y, 0xFFAAAAAA, false);
    }
}

package io.github.thefakedevs.taczextras.gameplay;

import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.data.gun.ShootParameters;
import com.atsuishio.superbwarfare.init.ModItems;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunShootEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import io.github.thefakedevs.taczextras.TaczExtras;
import io.github.thefakedevs.taczextras.network.UnderbarrelMotion;
import io.github.thefakedevs.taczextras.network.UnderbarrelMotion.Action;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

public final class Underbarrel {
    public enum Launcher {
        GP25("gp25"), M203("m203");

        public final ResourceLocation id;
        public final String nameKey;

        Launcher(String path) {
            id = ResourceLocation.fromNamespaceAndPath(TaczExtras.MOD_ID, path);
            nameKey = id.toLanguageKey("attachment");
        }
    }

    // Keep the pairing authoritative even when a foreign pack or a command supplies a custom stack.
    public enum Mount {
        AK74M("ak74m", Launcher.GP25),
        AK12("ak12", Launcher.GP25),
        M4A1("m4a1", Launcher.M203),
        M16A4("m16a4", Launcher.M203),
        MK18("mk18", Launcher.M203),
        URGI("urgi", Launcher.M203);

        public final ResourceLocation gunId;
        public final Launcher launcher;

        Mount(String rifle, Launcher launcher) {
            this.gunId = ResourceLocation.fromNamespaceAndPath("tacz", rifle);
            this.launcher = launcher;
        }

        private static final Map<ResourceLocation, Mount> BY_GUN = Arrays.stream(values())
                .collect(Collectors.toUnmodifiableMap(mount -> mount.gunId, mount -> mount));
    }

    public static final int RELOAD_TICKS = 50;
    private static final String LOADED = "tacz_extras:underbarrel_loaded";
    private static final Map<ServerPlayer, Reload> PENDING = new HashMap<>();
    private static final Map<ServerPlayer, Long> NEXT_INPUT = new HashMap<>();
    private static final ThreadLocal<ServerPlayer> LAUNCHING = new ThreadLocal<>();

    private record Reload(ItemStack gun, Mount mount, int slot, long finishTick) {}

    private Underbarrel() {}

    /** Returns null for a plain rifle, unrelated grip, or mismatched launcher. */
    public static Mount mount(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun == null) return null;
        Mount mount = Mount.BY_GUN.get(gun.getGunId(stack));
        return mount != null && mount.launcher.id.equals(gun.getAttachmentId(stack, AttachmentType.GRIP))
                ? mount : null;
    }

    public static boolean installed(ItemStack stack) {
        return mount(stack) != null;
    }

    public static boolean loaded(HolderLookup.Provider registries, ItemStack stack) {
        return installed(stack) && isLoaded(grip(registries, stack));
    }

    public static int reserve(Inventory inventory) {
        return inventory.countItem(ModItems.GRENADE_40MM.get());
    }

    private static ItemStack grip(HolderLookup.Provider registries, ItemStack stack) {
        return IGun.getIGunOrNull(stack).getAttachment(registries, stack, AttachmentType.GRIP);
    }

    private static boolean isLoaded(ItemStack attachment) {
        return attachment.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBoolean(LOADED);
    }

    private static void writeCharge(ServerPlayer player, ItemStack stack, ItemStack attachment, boolean loaded) {
        CustomData.update(DataComponents.CUSTOM_DATA, attachment, tag -> {
            if (loaded) tag.putBoolean(LOADED, true);
            else tag.remove(LOADED);
        });
        var savedData = attachment.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        IGun.getIGunOrNull(stack).setAttachmentTag(stack, AttachmentType.GRIP, savedData.copyTag());
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
    }

    public static void handle(ServerPlayer player, boolean reload) {
        if (!canOperate(player) || PENDING.containsKey(player)) return;
        if (!reload && sprintBlocksShot(player)) return;
        ItemStack stack = player.getMainHandItem();
        Mount mount = mount(stack);
        if (mount == null) return;
        ItemStack attachment = grip(player.registryAccess(), stack);
        if (attachment.isEmpty()) return;

        long tick = player.serverLevel().getGameTime();
        if (tick < NEXT_INPUT.getOrDefault(player, Long.MIN_VALUE)) return;
        NEXT_INPUT.put(player, tick + 4);
        boolean loaded = isLoaded(attachment);
        if (reload) {
            if (loaded || reserve(player.getInventory()) == 0) return;
            PENDING.put(player, new Reload(stack, mount, player.getInventory().selected, tick + RELOAD_TICKS));
            UnderbarrelMotion.send(player, Action.LOAD, player.getInventory().selected);
            var sound = m79().get(GunProp.SOUND_INFO).getReloadEmpty();
            if (sound != null) player.serverLevel().playSound(null, player, sound, SoundSource.PLAYERS, 0.85f, 1);
        } else if (loaded && shoot(player)) {
            writeCharge(player, stack, attachment, false);
            UnderbarrelMotion.send(player, Action.FIRE, player.getInventory().selected);
        }
    }

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        long tick = player.serverLevel().getGameTime();
        Long cooldown = NEXT_INPUT.get(player);
        if (cooldown != null && tick >= cooldown) NEXT_INPUT.remove(player);
        Reload reload = PENDING.get(player);
        if (reload == null) return;

        ItemStack stack = player.getMainHandItem();
        if (stack != reload.gun() || player.getInventory().selected != reload.slot()
                || !canOperate(player) || mount(stack) != reload.mount()) {
            cancelReload(player);
            return;
        }
        if (tick < reload.finishTick()) return;

        PENDING.remove(player);
        ItemStack attachment = grip(player.registryAccess(), stack);
        if (attachment.isEmpty() || isLoaded(attachment)) return;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (!inventory.getItem(slot).is(ModItems.GRENADE_40MM.get())) continue;
            inventory.removeItem(slot, 1);
            writeCharge(player, stack, attachment, true);
            return;
        }
    }

    public static void onPrimaryShoot(GunShootEvent event) {
        if (event.getShooter() instanceof ServerPlayer player) cancelReload(player);
    }

    private static void cancelReload(ServerPlayer player) {
        Reload reload = PENDING.remove(player);
        if (reload != null) UnderbarrelMotion.send(player, Action.CANCEL, reload.slot());
    }

    public static boolean isLaunching(Entity shooter) {
        return shooter != null && LAUNCHING.get() == shooter;
    }

    public static void onPlayerLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PENDING.remove(player);
            NEXT_INPUT.remove(player);
        }
    }

    public static boolean sprintBlocksShot(Player player) {
        return player.isSprinting() || IGunOperator.fromLivingEntity(player).getSynSprintTime() > 0;
    }

    /** A mounted player's controls and camera belong to the vehicle, even in an open seat. */
    public static boolean onFoot(Player player) {
        return player != null && player.isAlive() && !player.isSpectator() && !player.isPassenger();
    }

    public static boolean canOperate(Player player) {
        if (!onFoot(player) || player.containerMenu != player.inventoryMenu) return false;
        var operator = IGunOperator.fromLivingEntity(player);
        return !operator.getSynReloadState().getStateType().isReloading() && operator.getSynDrawCoolDown() <= 0;
    }

    private static GunData m79() {
        return GunData.from(new ItemStack(ModItems.M_79.get()));
    }

    private static boolean shoot(ServerPlayer player) {
        var level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 direction = player.getLookAngle();
        Vec3 muzzle = eye.add(direction.scale(0.55)).add(0, -0.15, 0);
        if (level.clip(new ClipContext(eye, muzzle, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                .getType() != HitResult.Type.MISS) muzzle = eye;
        var m79 = ModItems.M_79.get();
        GunData data = m79();
        // SBW feeds this argument directly to Projectile.shoot. The standalone M79's
        // spread would deflect even a stationary, aimed underbarrel shot by several blocks.
        var shot = new ShootParameters(player, player, level, muzzle, direction, data, 0.0, false, null, null);
        // The native shot creates the grenade synchronously and keeps SBW's collision and explosion behavior.
        LAUNCHING.set(player);
        try {
            if (!m79.shootBullet(shot)) return false;
        } finally {
            LAUNCHING.remove();
        }
        m79.playFireSounds(data, player, false);
        var firstPerson = data.get(GunProp.SOUND_INFO).getFire1P();
        if (firstPerson != null) player.playNotifySound(firstPerson, SoundSource.PLAYERS, 1, 1);
        return true;
    }
}

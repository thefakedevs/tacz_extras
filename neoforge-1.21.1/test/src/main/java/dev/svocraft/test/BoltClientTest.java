package dev.svocraft.test;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.client.gameplay.LocalPlayerBolt;
import com.tacz.guns.client.gameplay.LocalPlayerDataHolder;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Called by the client-only test runner on an isolated local world. */
public final class BoltClientTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("Client bolt: " + message);
    }

    public static void run(LocalPlayer player) {
        check(!IGunOperator.fromLivingEntity(player).getSynIsBolting(), "server still bolting");
        Inventory inv = player.getInventory();
        int slot = inv.selected;
        ItemStack old = inv.getItem(slot);
        ItemStack awp = GunItemBuilder.create().setId(ResourceLocation.parse("tacz:ai_awp"))
                .setCount(1).setAmmoCount(3).setAmmoInBarrel(false).setFireMode(FireMode.SEMI)
                .build(player.registryAccess());
        IGun gun = IGun.getIGunOrNull(awp);
        check(gun != null && !gun.hasBulletInBarrel(awp), "AWP missing");
        try {
            inv.setItem(slot, awp);
            LocalPlayerDataHolder data = new LocalPlayerDataHolder(player);
            LocalPlayerBolt action = new LocalPlayerBolt(data, player);
            data.isBolting = true;
            data.isCharging = true;
            action.bolt();
            check(data.isBolting && !data.clientStateLock, "charging must suppress retry");
            data.isCharging = false;
            gun.setBulletInBarrel(awp, true);
            action.bolt();
            check(!data.clientStateLock, "loaded chamber must suppress retry");
            gun.setBulletInBarrel(awp, false);
            gun.setCurrentAmmoCount(awp, 0);
            action.bolt();
            check(!data.isBolting && !data.clientStateLock, "empty magazine must clear a stale operation");
            gun.setCurrentAmmoCount(awp, 3);
            data.isBolting = true;
            action.bolt();
            check(data.isBolting && data.clientStateLock, "TaCZ must issue a new request and take its native lock");
            check(gun.getCurrentAmmoCount(awp) == 3 && !gun.hasBulletInBarrel(awp), "client consumed ammo");
        } finally {
            inv.setItem(slot, old);
        }
        System.out.println("EXTRAS PASS bolt-client");
    }
}

package dev.svocraft.test;

import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.shooter.GunScriptGuard;
import com.tacz.guns.entity.shooter.LivingEntityBolt;
import com.tacz.guns.entity.shooter.LivingEntityDrawGun;
import com.tacz.guns.entity.shooter.LivingEntityShoot;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.util.time.GunTime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.luaj.vm2.LuaValue;

/** Test mod only. Run atomically on the integrated server, before input can change slots. */
public final class BoltTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("Bolt: " + message);
    }

    public static void tick(ServerPlayer player, int tick) {
        if (tick != 70) return;
        Inventory inv = player.getInventory();
        int slot = inv.selected;
        ItemStack oldA = inv.getItem(0), oldB = inv.getItem(1);
        IGunOperator op = IGunOperator.fromLivingEntity(player);
        try {
            exercise(player, op, "ai_awp", false);
            exercise(player, op, "kar98", true);
        } finally {
            inv.setItem(0, oldA);
            inv.setItem(1, oldB);
            inv.selected = slot;
            op.initialData();
            op.draw(() -> inv.getItem(slot));
        }
        System.out.println("EXTRAS PASS bolt");
    }

    private static void exercise(ServerPlayer player, IGunOperator op, String model, boolean guardBeforeDraw) {
        ItemStack original = GunItemBuilder.create().setId(ResourceLocation.fromNamespaceAndPath("tacz", model))
                .setCount(1).setAmmoCount(3).setAmmoInBarrel(false).setFireMode(FireMode.SEMI)
                .build(player.registryAccess());
        IGun gun = IGun.getIGunOrNull(original);
        check(gun != null && gun.getCurrentAmmoCount(original) == 3, model + " setup");
        Inventory inv = player.getInventory();
        ItemStack other = original.copy();
        inv.setItem(0, original);
        inv.setItem(1, other);
        inv.selected = 0;
        op.initialData();
        op.draw(() -> inv.getItem(0));
        ShooterDataHolder data = op.getDataHolder();
        LivingEntityDrawGun draw = new LivingEntityDrawGun(player, data);
        LivingEntityBolt bolt = new LivingEntityBolt(data, player, draw, new LivingEntityShoot(player, data, draw));
        data.drawTimestamp = GunTime.nowMillis() - 10_000;
        data.shootTimestamp = -10_000;
        op.bolt();
        check(data.isBolting, model + " native start");
        // Advance the clock deterministically past the feed point without pausing the game.
        long timestamp = data.boltTimestamp -= 2_000;
        LuaValue marker = LuaValue.valueOf(42);
        data.scriptData = marker;
        inv.selected = 1;
        if (guardBeforeDraw) {
            inv.setItem(1, ItemStack.EMPTY);
            GunScriptGuard.run(data, player, data.currentGunId, "tick_bolt", bolt::tickBolt);
            check(!data.isBolting, "guard cancelled stale slot");
            inv.setItem(1, other);
        }
        op.draw(() -> inv.getItem(1));
        check(!data.isBolting && data.scriptData == null, "same-model replacement must not inherit state");
        inv.selected = 0;
        op.draw(() -> inv.getItem(0));
        check(data.isBolting && data.boltTimestamp == timestamp && data.scriptData == marker, model + " resume");
        GunScriptGuard.run(data, player, data.currentGunId, "tick_bolt", bolt::tickBolt);
        GunScriptGuard.run(data, player, data.currentGunId, "tick_bolt", bolt::tickBolt);
        check(!data.isBolting && !data.gunScriptFailed && gun.hasBulletInBarrel(original)
                && gun.getCurrentAmmoCount(original) == 2, model + " must feed exactly once");
        check(gun.getCurrentAmmoCount(other) == 3 && !gun.hasBulletInBarrel(other), "second weapon changed");

        gun.setBulletInBarrel(original, false);
        data.drawTimestamp = GunTime.nowMillis() - 10_000;
        data.shootTimestamp = -10_000;
        op.bolt();
        check(data.isBolting, model + " restart");
        inv.selected = 1;
        inv.setItem(0, ItemStack.EMPTY);
        op.draw(() -> inv.getItem(1));
        inv.setItem(0, original);
        inv.selected = 0;
        op.draw(() -> inv.getItem(0));
        check(!data.isBolting, model + " removed weapon state must expire");

        data.drawTimestamp = GunTime.nowMillis() - 10_000;
        data.shootTimestamp = -10_000;
        gun.setCurrentAmmoCount(original, 0);
        op.bolt();
        check(!data.isBolting, model + " empty magazine");
        gun.setCurrentAmmoCount(original, 2);
        gun.setBulletInBarrel(original, true);
        op.bolt();
        check(!data.isBolting, model + " loaded chamber");
        gun.setBulletInBarrel(original, false);
        op.bolt();
        check(data.isBolting, model + " start before reset");
        inv.selected = 1;
        // Same model, changed stack, draw packet has not arrived yet.
        GunScriptGuard.run(data, player, data.currentGunId, "tick_bolt", bolt::tickBolt);
        check(!data.isBolting, model + " same-ID guard");
        op.initialData();
        inv.selected = 0;
        op.draw(() -> inv.getItem(0));
        check(!data.isBolting, model + " reset discarded pending state");
    }
}

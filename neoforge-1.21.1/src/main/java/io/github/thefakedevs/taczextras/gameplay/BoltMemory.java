package io.github.thefakedevs.taczextras.gameplay;

import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.luaj.vm2.LuaValue;

import java.util.IdentityHashMap;

/**
 * TaCZ 1.2.0 guards scripts against mismatched gun IDs, but two stacks may share an ID.
 * Keep time and script data on the exact stack and let TaCZ feed the round on the next
 * guarded tick after draw. Never run the holstered gun's script on the new weapon.
 */
public final class BoltMemory {
    private record Saved(ResourceLocation id, long timestamp, LuaValue script) {}

    private final IdentityHashMap<ItemStack, Saved> pending = new IdentityHashMap<>();
    private ItemStack active;

    public static boolean enabled() {
        return TaczExtrasConfig.COMMON.enableEnhancedBolting.get()
                && TaczExtrasConfig.COMMON.preserveBoltOnGunSwap.get();
    }

    public void start(ItemStack stack) {
        // A duplicate request during the bolt must not change its original stack.
        if (active == null) {
            active = stack;
        }
    }

    public void finish() {
        active = null;
    }

    public boolean changed(ItemStack hand) {
        return active != null && active != hand;
    }

    public void suspend(ShooterDataHolder data) {
        if (active != null && data.isBolting && !active.isEmpty() && data.currentGunId != null
                && data.boltTimestamp >= 0 && !data.gunScriptFailed) {
            pending.put(active, new Saved(data.currentGunId, data.boltTimestamp, data.scriptData));
        }
        active = null;
    }

    public void resume(ShooterDataHolder data, Player owner) {
        // Discard dropped, replaced, transferred or otherwise invalid stacks.
        pending.keySet().removeIf(stack -> stack.isEmpty() || owner.getInventory().items.stream()
                .noneMatch(candidate -> candidate == stack));
        ItemStack stack = owner.getMainHandItem();
        if (data.currentGunItem == null || data.currentGunItem.get() != stack) {
            return;
        }
        Saved saved = pending.remove(stack);
        if (saved != null && saved.id().equals(data.currentGunId) && stack.getItem() instanceof IGun gun
                && saved.id().equals(gun.getGunId(stack)) && !data.gunScriptFailed) {
            data.boltTimestamp = saved.timestamp();
            data.scriptData = saved.script();
            data.isBolting = true;
            active = stack;
        }
    }
}

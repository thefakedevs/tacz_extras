package dev.svocraft.test;

import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.event.common.EntityKillByGunEvent;
import com.tacz.guns.client.event.ClientHitMark;
import com.tacz.guns.client.event.RenderCrosshairEvent;
import com.tacz.guns.client.gui.overlay.KillAmountOverlay;
import dev.svocraft.test.mixin.CrosshairProbe;
import dev.svocraft.test.mixin.KillAmountProbe;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.fml.LogicalSide;

import java.util.ArrayList;
import java.util.List;

public final class FeedbackTest {
    private static final List<ResourceLocation> cues = new ArrayList<>();
    private static boolean tracing;

    public static boolean capture(ResourceLocation id) {
        if (!tracing) return false;
        cues.add(id);
        return true;
    }

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError("TaCZ feedback: " + name + " " + cues);
    }

    private static void verify(Minecraft mc, boolean mute, boolean hide, boolean hideAmount) {
        var config = TaczExtrasConfig.CLIENT;
        config.muteConfirmations.set(mute);
        config.hideHitMarkers.set(hide);
        config.hideKillAmount.set(hideAmount);
        RenderCrosshairEvent.resetTimestamps();
        KillAmountOverlay.resetTimestamp();
        cues.clear();
        var id = ResourceLocation.fromNamespaceAndPath("tacz", "ak47");
        var target = EntityType.HUSK.create(mc.level);
        check(target != null, "husk");
        for (boolean head : new boolean[]{false, true}) {
            ClientHitMark.onEntityHurt(new EntityHurtByGunEvent.Post(null, target, mc.player, id, id,
                    5, null, head, 2, LogicalSide.CLIENT));
            check((CrosshairProbe.hit() >= 0) == !hide, "hit marker");
            check((CrosshairProbe.head() >= 0) == (head && !hide), "headshot marker");
            check(cues.size() == (mute ? 0 : head ? 2 : 1), "hit sounds");
        }
        ClientHitMark.onEntityKill(new EntityKillByGunEvent(null, target, mc.player, id, id,
                20, null, true, 2, LogicalSide.CLIENT));
        check(cues.size() == (mute ? 0 : 3), "kill sound");
        check((CrosshairProbe.kill() >= 0) == !hide, "kill marker");
        check(KillAmountProbe.count() == (hideAmount ? 0 : 1), "kill counter");
        check((KillAmountProbe.timestamp() >= 0) == !hideAmount, "counter animation");
        if (!mute && !hide) System.out.println("EXTRAS control cues " + cues);
    }

    public static void run(Minecraft mc) {
        var config = TaczExtrasConfig.CLIENT;
        check(config.muteConfirmations.get() && config.hideHitMarkers.get() && config.hideKillAmount.get(), "defaults");
        tracing = true;
        try {
            verify(mc, true, true, true);
            verify(mc, false, false, false);
            verify(mc, true, false, true);
            verify(mc, false, true, false);
        } finally {
            tracing = false;
            config.muteConfirmations.set(true);
            config.hideHitMarkers.set(true);
            config.hideKillAmount.set(true);
            RenderCrosshairEvent.resetTimestamps();
            KillAmountOverlay.resetTimestamp();
        }
        System.out.println("EXTRAS PASS feedback native=3 muted=0, hit/head/kill markers and bottom counter off");
    }
}

package io.github.thefakedevs.taczextras;

import com.tacz.guns.api.resource.ResourceManager;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.gameplay.TracerBroadcast;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel;
import io.github.thefakedevs.taczextras.network.TracerSegments;
import io.github.thefakedevs.taczextras.gameplay.body.StandingBody;
import io.github.thefakedevs.taczextras.network.UnderbarrelAction;
import io.github.thefakedevs.taczextras.network.UnderbarrelMotion;
import io.github.thefakedevs.taczextras.registry.ModParticles;
import io.github.thefakedevs.taczextras.registry.ModSounds;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

@Mod(TaczExtras.MOD_ID)
public final class TaczExtras {
    public static final String MOD_ID = "tacz_extras";

    public TaczExtras(IEventBus modBus, ModContainer container) {
        ModParticles.register(modBus);
        ModSounds.register(modBus);
        TaczExtrasConfig.register(container);
        ResourceManager.registerExportResource(TaczExtras.class, "/assets/tacz_extras/gunpack/svo_underbarrel");
        modBus.addListener(TracerSegments::register);
        NeoForge.EVENT_BUS.addListener(StandingBody::sampleMotion);
        modBus.addListener(UnderbarrelAction::register);
        modBus.addListener(UnderbarrelMotion::register);
        NeoForge.EVENT_BUS.addListener(TracerBroadcast::flush);
        NeoForge.EVENT_BUS.addListener(Underbarrel::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(Underbarrel::onPlayerLeave);
        NeoForge.EVENT_BUS.addListener(Underbarrel::onPrimaryShoot);
    }
}

package io.github.thefakedevs.taczextras;

import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.gameplay.TracerBroadcast;
import io.github.thefakedevs.taczextras.gameplay.body.StandingBody;
import io.github.thefakedevs.taczextras.network.TracerSegments;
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
        modBus.addListener(TracerSegments::register);
        NeoForge.EVENT_BUS.addListener(TracerBroadcast::flush);
        NeoForge.EVENT_BUS.addListener(StandingBody::sampleMotion);
    }
}

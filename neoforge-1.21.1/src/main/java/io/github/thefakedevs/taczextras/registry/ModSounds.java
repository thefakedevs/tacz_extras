package io.github.thefakedevs.taczextras.registry;

import io.github.thefakedevs.taczextras.TaczExtras;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public final class ModSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, TaczExtras.MOD_ID);

    public static final Supplier<SoundEvent> BULLET_HIT_GENERIC = register("bullet_hit_generic");
    public static final Supplier<SoundEvent> BULLET_HIT_METAL = register("bullet_hit_metal");
    public static final Supplier<SoundEvent> BULLET_HIT_WATER = register("bullet_hit_water");

    private ModSounds() {}

    private static Supplier<SoundEvent> register(String name) {
        return SOUNDS.register(name, SoundEvent::createVariableRangeEvent);
    }

    public static void register(IEventBus eventBus) {
        SOUNDS.register(eventBus);
    }
}

package io.github.thefakedevs.taczextras.mixin.common;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.tacz.guns.sound.SoundManager;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.gameplay.GunSoundProfiles;
import io.github.thefakedevs.taczextras.gameplay.ShotProfile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = SoundManager.class, remap = false)
abstract class SoundManagerMixin {
    // Both the packet and the server recipient filter must see the same effective radius.
    @WrapMethod(method = "sendSoundToNearby", remap = false, require = 1)
    private static void taczExtras$shot(LivingEntity source, int distance, ResourceLocation gunId,
                                        ResourceLocation displayId, String name, float volume, float pitch,
                                        Operation<Void> original) {
        boolean suppressed = SoundManager.SILENCE_3P_SOUND.equals(name);
        if (suppressed || SoundManager.SHOOT_3P_SOUND.equals(name)) {
            ShotProfile profile = GunSoundProfiles.server(gunId);
            if (profile != null) {
                volume = profile.volume(suppressed);
                distance = profile.remoteDistance(suppressed, TaczExtrasConfig.COMMON.fireSoundDistanceOverride.get(),
                        distance);
            }
        }
        original.call(source, distance, gunId, displayId, name, volume, pitch);
    }
}

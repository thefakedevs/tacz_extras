package io.github.thefakedevs.taczextras.gameplay;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.client.resource.index.ClientGunIndex;
import com.tacz.guns.config.common.GunConfig;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Shared sound adjustment logic for the SoundPlayManager mixins.
 * Kept out of the mixin classes so that version-specific mixins can reuse it.
 */
public final class GunSoundAdjuster {
    private GunSoundAdjuster() {
    }

    public static float shootVolume(Entity entity, float originalVolume) {
        GunSoundProfiles.Profile profile = resolveProfile(entity);
        return profile == null ? originalVolume : 0.8f * profile.fire();
    }

    public static int shootDistance(Entity entity, int originalDistance) {
        GunSoundProfiles.Profile profile = resolveProfile(entity);
        if (profile == null) {
            return originalDistance;
        }
        int configuredDistance = TaczExtrasConfig.COMMON.fireSoundDistanceOverride.get();
        int baseDistance = configuredDistance > 0
                ? configuredDistance
                : GunConfig.DEFAULT_GUN_FIRE_SOUND_DISTANCE.get();
        return Math.max(0, (int) (baseDistance * profile.fire()));
    }

    public static float silenceVolume(Entity entity, float originalVolume) {
        GunSoundProfiles.Profile profile = resolveProfile(entity);
        return profile == null ? originalVolume : 0.6f * profile.silence();
    }

    public static int silenceDistance(Entity entity, int originalDistance) {
        GunSoundProfiles.Profile profile = resolveProfile(entity);
        return profile == null
                ? originalDistance
                : Math.max(0, (int) (GunConfig.DEFAULT_GUN_SILENCE_SOUND_DISTANCE.get()
                * profile.silence()));
    }

    private static GunSoundProfiles.Profile resolveProfile(Entity entity) {
        if (!TaczExtrasConfig.COMMON.enableGunSoundPatch.get()
                || !(entity instanceof LivingEntity livingEntity)) {
            return null;
        }
        ResourceLocation gunId = GunSoundProfiles.getHeldGunId(livingEntity);
        if (gunId == null) {
            return null;
        }
        GunData gunData = TimelessAPI.getClientGunIndex(gunId)
                .map(ClientGunIndex::getGunData)
                .orElse(null);
        return gunData == null ? null : GunSoundProfiles.resolve(gunId, gunData);
    }
}

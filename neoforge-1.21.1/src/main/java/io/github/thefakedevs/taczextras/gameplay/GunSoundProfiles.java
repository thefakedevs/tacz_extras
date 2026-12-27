package io.github.thefakedevs.taczextras.gameplay;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.FireSound;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.resources.ResourceLocation;

public final class GunSoundProfiles {
    private GunSoundProfiles() {}

    public static ShotProfile server(ResourceLocation gunId) {
        if (gunId == null || !TaczExtrasConfig.COMMON.enableGunSoundPatch.get()) {
            return null;
        }
        CommonGunIndex index = TimelessAPI.getCommonGunIndex(gunId).orElse(null);
        return index == null ? null : resolve(gunId, index.getGunData());
    }

    public static ShotProfile resolve(ResourceLocation gunId, GunData data) {
        if (gunId == null || data == null || data.getFireSound() == null) {
            return null;
        }
        FireSound sound = data.getFireSound();
        return ShotProfile.resolve(gunId.toString(), TaczExtrasConfig.COMMON.useBundledGunSoundProfiles.get(),
                sound.getFireMultiplier(), sound.getSilenceMultiplier());
    }
}

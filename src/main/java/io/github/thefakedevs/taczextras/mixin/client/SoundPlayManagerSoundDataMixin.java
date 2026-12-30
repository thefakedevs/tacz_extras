package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.client.resource.pojo.display.SoundData;
import com.tacz.guns.client.sound.SoundPlayManager;
import io.github.thefakedevs.taczextras.gameplay.GunSoundAdjuster;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Sound adjustments for TACZ 1.2.0+, where {@code playClientSound} takes {@link SoundData}.
 * Applied only when that class exists (see {@code TaczExtrasMixinPlugin}).
 */
@Mixin(value = SoundPlayManager.class, remap = false)
public abstract class SoundPlayManagerSoundDataMixin {
    @Unique
    private static final String TACZ_EXTRAS$SOUND_DATA_PLAY_SOUND =
            "Lcom/tacz/guns/client/sound/SoundPlayManager;playClientSound("
                    + "Lnet/minecraft/world/entity/Entity;"
                    + "Lcom/tacz/guns/client/resource/pojo/display/SoundData;FFIZIZZ)"
                    + "Lcom/tacz/guns/client/sound/GunSoundInstance;";

    @ModifyArg(
            method = "playShootSound",
            at = @At(value = "INVOKE", target = TACZ_EXTRAS$SOUND_DATA_PLAY_SOUND, remap = false),
            index = 2,
            require = 0,
            remap = false
    )
    private static float taczExtras$adjustShootVolume(
            Entity entity, SoundData soundData, float volume, float pitch, int distance,
            boolean mono, int concurrencyLimit, boolean trackEntity, boolean relative
    ) {
        return GunSoundAdjuster.shootVolume(entity, volume);
    }

    @ModifyArg(
            method = "playShootSound",
            at = @At(value = "INVOKE", target = TACZ_EXTRAS$SOUND_DATA_PLAY_SOUND, remap = false),
            index = 4,
            require = 0,
            remap = false
    )
    private static int taczExtras$adjustShootDistance(
            Entity entity, SoundData soundData, float volume, float pitch, int distance,
            boolean mono, int concurrencyLimit, boolean trackEntity, boolean relative
    ) {
        return GunSoundAdjuster.shootDistance(entity, distance);
    }

    @ModifyArg(
            method = "playSilenceSound",
            at = @At(value = "INVOKE", target = TACZ_EXTRAS$SOUND_DATA_PLAY_SOUND, remap = false),
            index = 2,
            require = 0,
            remap = false
    )
    private static float taczExtras$adjustSilenceVolume(
            Entity entity, SoundData soundData, float volume, float pitch, int distance,
            boolean mono, int concurrencyLimit, boolean trackEntity, boolean relative
    ) {
        return GunSoundAdjuster.silenceVolume(entity, volume);
    }

    @ModifyArg(
            method = "playSilenceSound",
            at = @At(value = "INVOKE", target = TACZ_EXTRAS$SOUND_DATA_PLAY_SOUND, remap = false),
            index = 4,
            require = 0,
            remap = false
    )
    private static int taczExtras$adjustSilenceDistance(
            Entity entity, SoundData soundData, float volume, float pitch, int distance,
            boolean mono, int concurrencyLimit, boolean trackEntity, boolean relative
    ) {
        return GunSoundAdjuster.silenceDistance(entity, distance);
    }
}

package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.resource.pojo.display.SoundData;
import com.tacz.guns.client.sound.GunSoundInstance;
import com.tacz.guns.client.sound.SoundPlayManager;
import com.tacz.guns.config.common.GunConfig;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import io.github.thefakedevs.taczextras.client.audio.RemoteShotAudio;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.gameplay.GunSoundProfiles;
import io.github.thefakedevs.taczextras.gameplay.ShotProfile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(value = SoundPlayManager.class, remap = false)
abstract class SoundPlayManagerMixin {
    @Unique
    private static final String TACZ_EXTRAS$PLAY =
            "Lcom/tacz/guns/client/sound/SoundPlayManager;playClientSound("
            + "Lnet/minecraft/world/entity/Entity;Lcom/tacz/guns/client/resource/pojo/display/SoundData;"
            + "FFIZIZZ)Lcom/tacz/guns/client/sound/GunSoundInstance;";

    // ClientHitMark routes the shooter's three feedback sounds here, even with custom gun packs.
    @Inject(method = {"playFleshHitSound", "playHeadHitSound", "playKillSound"},
            at = @At("HEAD"), cancellable = true, require = 3)
    private static void taczExtras$muteConfirmations(CallbackInfo ci) {
        if (TaczExtrasConfig.CLIENT.muteConfirmations.get()) ci.cancel();
    }

    // The first branch plays shoot_3p and silence_3p. The second plays other gun sounds.
    @WrapOperation(method = "lambda$playMessageSound$2",
            at = @At(value = "INVOKE", target = TACZ_EXTRAS$PLAY, ordinal = 0), require = 1)
    private static GunSoundInstance taczExtras$remoteShot(Entity source, SoundData data, float volume,
                                                          float pitch, int radius, boolean enabled, int limit,
                                                          boolean tracking, boolean relative,
                                                          Operation<GunSoundInstance> original) {
        return RemoteShotAudio.play(source, data.getSound(),
                () -> original.call(source, data, volume, pitch, radius, enabled, limit, tracking, relative));
    }

    @ModifyArgs(method = "playShootSound", at = @At(value = "INVOKE", target = TACZ_EXTRAS$PLAY), require = 1)
    private static void taczExtras$shoot(Args args, LivingEntity player, GunDisplayInstance display, GunData data) {
        taczExtras$adjustShot(args, player, data, false);
    }

    @ModifyArgs(method = "playSilenceSound", at = @At(value = "INVOKE", target = TACZ_EXTRAS$PLAY), require = 1)
    private static void taczExtras$silence(Args args, LivingEntity player, GunDisplayInstance display, GunData data) {
        taczExtras$adjustShot(args, player, data, true);
    }

    @Unique
    private static void taczExtras$adjustShot(Args args, LivingEntity player, GunData data, boolean suppressed) {
        if (!TaczExtrasConfig.COMMON.enableGunSoundPatch.get()) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof IGun gun)) {
            return;
        }
        ShotProfile profile = GunSoundProfiles.resolve(gun.getGunId(held), data);
        if (profile == null) {
            return;
        }
        int base = suppressed ? GunConfig.DEFAULT_GUN_SILENCE_SOUND_DISTANCE.get()
                : GunConfig.DEFAULT_GUN_FIRE_SOUND_DISTANCE.get();
        // Keep SoundData volume/pitch overrides, tracking and concurrency handling intact.
        args.set(2, profile.volume(suppressed));
        args.set(4, profile.localDistance(suppressed, TaczExtrasConfig.COMMON.fireSoundDistanceOverride.get(), base));
    }
}

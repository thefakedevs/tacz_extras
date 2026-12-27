package dev.svocraft.test.mixin;

import com.tacz.guns.network.message.ServerMessageSound;
import dev.svocraft.test.SoundTest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerMessageSound.class, remap = false)
abstract class PacketSoundProbeMixin {
    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void test$observe(CallbackInfo call) {
        ServerMessageSound packet = (ServerMessageSound) (Object) this;
        SoundTest.capture(packet.getVolume(), packet.getDistance());
    }
}

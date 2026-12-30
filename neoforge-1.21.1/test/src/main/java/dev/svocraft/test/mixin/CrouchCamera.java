package dev.svocraft.test.mixin;

import dev.svocraft.test.CrouchProbe;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CrouchCamera {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(double x, double y, double z);

    @Inject(method = "setup", at = @At("TAIL"))
    private void crouchView(BlockGetter level, Entity entity, boolean thirdPerson, boolean front, float tick, CallbackInfo ci) {
        if (!Boolean.getBoolean("svo.crouch.test") || !thirdPerson) return;
        if (CrouchProbe.front) {
            setPosition(entity.getX(),entity.getY()+.97,entity.getZ()+2.13);
            setRotation(180,2);
        } else {
            setPosition(entity.getX()+2.16,entity.getY()+1.10,entity.getZ()+.18);
            setRotation(90,5);
        }
    }
}

package dev.svocraft.test.mixin;

import dev.svocraft.test.ProneTest;
import dev.svocraft.test.PronePlay;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class ProneCamera {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(double x, double y, double z);

    @Inject(method = "setup", at = @At("TAIL"))
    private void sideView(BlockGetter level, Entity entity, boolean thirdPerson, boolean front, float tick, CallbackInfo ci) {
        if (PronePlay.ENABLED && PronePlay.view != 0 && thirdPerson
                && entity instanceof net.minecraft.world.entity.player.Player player) {
            float yaw = player.yBodyRot;
            boolean low = player.getPose() == net.minecraft.world.entity.Pose.SWIMMING;
            var origin = entity.getPosition(tick);
            if (PronePlay.view == 2) {
                var eye = origin.add(0, low ? 3.25 : 4.65, 0);
                setPosition(eye.x, eye.y, eye.z);
                setRotation(yaw, 90);
            } else {
                var eye = origin.add(new net.minecraft.world.phys.Vec3(3.2, low ? .85 : 1.4, 0)
                        .yRot((float) Math.toRadians(-yaw)));
                setPosition(eye.x, eye.y, eye.z);
                setRotation(yaw + 90, 8);
            }
            return;
        }
        if (!ProneTest.viewing || !thirdPerson) return;
        if (ProneTest.upright) {
            if (ProneTest.overhead) {
                setPosition(entity.getX(), entity.getY()+.97, entity.getZ()+2.13);
                setRotation(180, 2);
            } else {
                setPosition(entity.getX()+2.16, entity.getY()+1.10, entity.getZ()+.18);
                setRotation(90, 5);
            }
        } else if (ProneTest.overhead) {
            setPosition(entity.getX(), entity.getY()+1.95, entity.getZ()+.23);
            setRotation(90, 90);
        } else {
            setPosition(entity.getX()+1.80, entity.getY()+.57, entity.getZ()+.20);
            setRotation(90, 8);
        }
    }
}

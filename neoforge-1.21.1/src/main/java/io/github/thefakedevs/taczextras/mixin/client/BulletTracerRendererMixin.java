package io.github.thefakedevs.taczextras.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.renderer.entity.EntityBulletRenderer;
import com.tacz.guns.entity.EntityKineticBullet;
import io.github.thefakedevs.taczextras.client.ShooterTracers;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EntityBulletRenderer.class, remap = false)
abstract class BulletTracerRendererMixin {
    @Inject(method = "renderTracerAmmo", at = @At("HEAD"), cancellable = true)
    private void taczExtras$replaceConfirmedTracer(EntityKineticBullet bullet, float[] color, float partialTick,
                                                   PoseStack pose, int light, CallbackInfo ci) {
        if (bullet.level() instanceof ClientLevel level && ShooterTracers.replaces(level, bullet.getId(), partialTick)) {
            ci.cancel();
        }
    }
}

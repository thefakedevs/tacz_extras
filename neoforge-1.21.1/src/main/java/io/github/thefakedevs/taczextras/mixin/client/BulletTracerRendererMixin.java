package io.github.thefakedevs.taczextras.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.renderer.entity.EntityBulletRenderer;
import com.tacz.guns.entity.EntityKineticBullet;
import io.github.thefakedevs.taczextras.client.ShooterTracers;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import io.github.thefakedevs.taczextras.network.TracerSegments;
import net.minecraft.client.Minecraft;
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
        if (bullet.level() instanceof ClientLevel level && ShooterTracers.replaces(level, bullet.getId())) {
            ci.cancel();
            return;
        }
        // The entity can arrive one tick ahead of the first confirmed segment. Avoid flashing its
        // muzzle-offset model in first person during that hand-off on servers with the new channel.
        Minecraft mc = Minecraft.getInstance();
        if (bullet.tickCount <= 1 && mc.options.getCameraType().isFirstPerson() && bullet.ownedBy(mc.player)
                && TaczExtrasConfig.CLIENT.showShooterTracers.get() && mc.getConnection() != null
                && mc.getConnection().hasChannel(TracerSegments.TYPE)) {
            ci.cancel();
        }
    }
}

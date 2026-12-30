package dev.svocraft.test.mixin;

import com.atsuishio.superbwarfare.client.renderer.projectile.BasicProjectileRenderer;
import com.atsuishio.superbwarfare.entity.projectile.GunGrenadeEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.svocraft.test.UnderbarrelTest;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BasicProjectileRenderer.class, remap = false)
abstract class GrenadeDrawProbe {
    @Inject(method = "render", at = @At(value = "INVOKE", ordinal = 0, shift = At.Shift.AFTER,
            target = "Lcom/github/mcmodderanchor/simplebedrockmodel/v2/common/model/runtime/BakedModelInstance;"
                    + "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
                    + "Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/RenderType;II)V"))
    private void trackDraw(Entity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers,
                           int light, CallbackInfo ci) {
        if (entity instanceof GunGrenadeEntity) UnderbarrelTest.drewGrenade(true);
    }
}

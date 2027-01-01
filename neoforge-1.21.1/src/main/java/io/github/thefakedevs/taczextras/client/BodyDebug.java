package io.github.thefakedevs.taczextras.client;

import com.mojang.math.Axis;
import io.github.thefakedevs.taczextras.TaczExtras;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

@EventBusSubscriber(modid = TaczExtras.MOD_ID, value = Dist.CLIENT)
public final class BodyDebug {
    private BodyDebug() {}

    // Use the vanilla F3+B switch and visibility rules. Never change the debug setting here.
    @SubscribeEvent
    public static void onRender(RenderPlayerEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!mc.getEntityRenderDispatcher().shouldRenderHitBoxes() || mc.showOnlyReducedInfo()
                || event.getEntity().isInvisible()) return;
        draw(event);
    }

    public static void draw(RenderPlayerEvent.Post event) {
        var body = PlayerBody.forHits(event.getEntity(), event.getPartialTick());
        if (body == null) return;
        var stack = event.getPoseStack();
        var buffer = event.getMultiBufferSource().getBuffer(RenderType.lines());
        stack.pushPose();
        // PlayerRenderer already lowered its stack for a crouching model. Body boxes,
        // like bullet rays, are relative to the feet and include that offset once.
        if (body.crouching()) {
            var offset = event.getRenderer().getRenderOffset(
                    (net.minecraft.client.player.AbstractClientPlayer) event.getEntity(), event.getPartialTick());
            stack.translate(-offset.x, -offset.y, -offset.z);
        }
        stack.mulPose(Axis.YP.rotationDegrees(-body.yaw()));
        stack.scale(body.scale(), body.scale(), body.scale());
        for (var box : body.boxes()) {
            stack.pushPose();
            stack.translate(box.centre.x, box.centre.y, box.centre.z);
            stack.mulPose(box.rotation());
            int rgb = switch (box.part) {
                case HEAD -> 0xffc43d;
                case TORSO -> 0x7aff66;
                case ARM -> 0x20e5ff;
                case LEG -> 0xff79ec;
            };
            LevelRenderer.renderLineBox(stack, buffer, box.bounds.inflate(.003),
                    (rgb >> 16) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, 1f);
            stack.popPose();
        }
        stack.popPose();
    }
}

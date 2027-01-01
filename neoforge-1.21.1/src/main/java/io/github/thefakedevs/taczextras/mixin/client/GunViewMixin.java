package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.BedrockGunModel;
import io.github.thefakedevs.taczextras.client.UnderbarrelSight;
import io.github.thefakedevs.taczextras.client.UnderbarrelView;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = BedrockGunModel.class, remap = false)
abstract class GunViewMixin {
    // This overload is called by TaCZ after it poses both hands and before it draws the attachments.
    @WrapMethod(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/client/renderer/RenderType;"
            + "IILnet/minecraft/client/renderer/MultiBufferSource;)V")
    private void taczExtras$poseUnderbarrel(PoseStack pose, ItemStack stack, ItemDisplayContext context,
                                           RenderType type, int light, int overlay, MultiBufferSource buffers,
                                           Operation<Void> original) {
        BedrockGunModel model = (BedrockGunModel) (Object) this;
        var mount = context.firstPerson() && model.getRenderHand() ? Underbarrel.mount(stack) : null;
        if (mount != null) {
            float travel = UnderbarrelView.pose(model, mount, pose, buffers, light);
            float open = UnderbarrelSight.openAmount();
            var leaf = open > 0 ? UnderbarrelSight.ladder(mount.launcher) : null;
            var attachment = travel > 0 ? UnderbarrelSight.model(mount.launcher) : null;
            var sleeve = attachment == null ? null : attachment.getNode("m203_slide");
            if (leaf != null || sleeve != null) {
                // The attachment model is shared with the inventory and other players.
                float folded = leaf == null ? 0 : leaf.xRot;
                float closed = sleeve == null ? 0 : sleeve.z;
                try {
                    if (leaf != null) leaf.xRot = folded * (1 - open);
                    if (sleeve != null) sleeve.z = closed - travel;
                    original.call(pose, stack, context, type, light, overlay, buffers);
                } finally {
                    if (leaf != null) leaf.xRot = folded;
                    if (sleeve != null) sleeve.z = closed;
                }
                return;
            }
        }
        original.call(pose, stack, context, type, light, overlay, buffers);
    }
}

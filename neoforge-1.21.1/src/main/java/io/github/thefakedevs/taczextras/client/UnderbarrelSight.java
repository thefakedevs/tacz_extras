package io.github.thefakedevs.taczextras.client;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.nbt.AttachmentItemDataAccessor;
import com.tacz.guns.client.model.BedrockAttachmentModel;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.resource.index.ClientAttachmentVariantIndex;
import com.tacz.guns.util.math.Easing;
import com.tacz.guns.util.math.MathUtil;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel.Launcher;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel.Mount;
import io.github.thefakedevs.taczextras.mixin.client.AttachmentZoomAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** One local sight after the gun's last TaCZ zoom. No extra zoom index is written to the optic. */
public final class UnderbarrelSight {
    private static final float SWITCH_TICKS = 5;
    // Both scales were drawn for this projection, including on rifles with a narrower iron view.
    private static final float LADDER_FOV = 40;
    private static int slot = -1;
    private static Mount selectedMount;
    private static ResourceLocation scope;
    private static boolean selected;
    private static float from;
    private static float started;

    private UnderbarrelSight() {}

    /** Called only after TaCZ has accepted a sight switch in ADS. */
    public static boolean consumeSwitch() {
        var client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        if (!Underbarrel.onFoot(player) || !client.options.getCameraType().isFirstPerson()) return false;
        ItemStack stack = player.getMainHandItem();
        var mount = Underbarrel.mount(stack);
        if (mount == null) return false;
        if (UnderbarrelView.aimWeight(1) < 1) return true;
        if (slot != player.getInventory().selected || !matches(stack)) reset();
        IGun gun = IGun.getIGunOrNull(stack);
        ResourceLocation id = gun.getAttachmentId(stack, AttachmentType.SCOPE);
        int count = zoomCount(player, stack, gun, id);
        int index = AttachmentItemDataAccessor.getZoomNumberFromTag(gun.getAttachmentTag(stack, AttachmentType.SCOPE));
        if (!selected && Math.floorMod(index, count) != count - 1) return false;

        from = blend();
        started = now(player);
        slot = player.getInventory().selected;
        selectedMount = mount;
        scope = id;
        selected = !selected;
        // On the way back let TaCZ wrap the actual variable optic to its first setting.
        return selected || count == 1;
    }

    private static int zoomCount(LocalPlayer player, ItemStack stack, IGun gun, ResourceLocation id) {
        if (DefaultAssets.isEmptyAttachmentId(id)) return 1;
        var variant = TimelessAPI.getClientAttachmentVariantIndex(
                gun.getAttachment(player.registryAccess(), stack, AttachmentType.SCOPE));
        var index = TimelessAPI.getClientAttachmentIndex(id);
        var zoom = variant.map(ClientAttachmentVariantIndex::getZoom)
                .orElseGet(() -> index.map(v -> ((AttachmentZoomAccessor) v).taczExtras$zoomSteps()).orElse(null));
        var views = variant.map(ClientAttachmentVariantIndex::getViews)
                .orElseGet(() -> index.map(v -> v.getViews()).orElse(null));
        var fovs = variant.map(ClientAttachmentVariantIndex::getViewsFov)
                .orElseGet(() -> index.map(v -> v.getViewsFov()).orElse(null));
        int count = Math.max(zoom == null ? 0 : zoom.length, views == null ? 0 : views.length);
        return Math.max(count, fovs == null ? 1 : Math.max(1, fovs.length));
    }

    public static void tick(LocalPlayer player) {
        if (slot < 0) return;
        if (!Underbarrel.onFoot(player) || player.getInventory().selected != slot
                || !matches(player.getMainHandItem()) || player.tickCount + 1 < started
                || !selected && player.tickCount >= started + SWITCH_TICKS) {
            reset();
        }
    }

    private static void reset() {
        slot = -1;
        selectedMount = null;
        scope = null;
        selected = false;
        from = 0;
    }

    private static boolean matches(ItemStack stack) {
        return selectedMount != null && Underbarrel.mount(stack) == selectedMount
                && scope.equals(IGun.getIGunOrNull(stack).getAttachmentId(stack, AttachmentType.SCOPE));
    }

    private static float now(LocalPlayer player) {
        return player.tickCount + Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
    }

    public static boolean selected() {
        return selected && blend() > 0;
    }

    public static float blend() {
        if (slot < 0) return 0;
        var client = Minecraft.getInstance();
        var player = client.player;
        if (!Underbarrel.onFoot(player) || !client.options.getCameraType().isFirstPerson()
                || player.getInventory().selected != slot || !matches(player.getMainHandItem())) return 0;
        float t = Mth.clamp((now(player) - started) / SWITCH_TICKS, 0, 1);
        return Mth.lerp(t * t * (3 - 2 * t), from, selected ? 1 : 0);
    }

    public static BedrockAttachmentModel model(Launcher launcher) {
        return TimelessAPI.getClientAttachmentIndex(launcher.id)
                .map(index -> index.getAttachmentModel()).orElse(null);
    }

    public static BedrockPart ladder(Launcher launcher) {
        var model = model(launcher);
        return model == null ? null : model.getNode(launcher == Launcher.GP25 ? "gp25_ladder" : "m203_ladder");
    }

    public static float openAmount() {
        float weight = blend();
        if (weight == 0) return 0;
        var client = Minecraft.getInstance();
        float aim = IClientPlayerGunOperator.fromLocalPlayer(client.player)
                .getClientAimingProgress(client.getTimer().getGameTimeDeltaPartialTick(false));
        return weight * aim;
    }

    public static List<BedrockPart> sightPath(BedrockGunModel gun) {
        var attachment = selectedMount == null ? null : model(selectedMount.launcher);
        var view = attachment == null ? null : attachment.getScopeViewPath(0);
        var mount = gun.getNode("grip_pos");
        if (view == null || mount == null) return null;
        List<BedrockPart> path = new ArrayList<>();
        for (var node = mount; node != null; node = node.getParent()) path.addFirst(node);
        path.addAll(view);
        return path;
    }

    public static float zoom(float original) {
        float weight = blend();
        if (weight == 0) return original;
        float iron = TimelessAPI.getGunDisplay(Minecraft.getInstance().player.getMainHandItem())
                .map(GunDisplayInstance::getIronZoom).orElse(1f);
        return 1f / Mth.lerp(weight, 1f / original, 1f / iron);
    }

    public static float modelFov(float original) {
        float weight = blend();
        return Mth.lerp(weight, original, LADDER_FOV);
    }

    public static double sensitivityFov(double original, double base) {
        float aimWeight = UnderbarrelView.aimWeight(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false));
        if (blend() == 0 && aimWeight == 1) return original;
        var player = Minecraft.getInstance().player;
        float progress = IGunOperator.fromLivingEntity(player).getSynAimingProgress() * aimWeight;
        var stack = player.getMainHandItem();
        float magnification = zoom(IGun.getIGunOrNull(stack).getAimingZoom(stack));
        return MathUtil.magnificationToFov(1 + (magnification - 1) * Easing.easeInExpo(progress), base);
    }
}

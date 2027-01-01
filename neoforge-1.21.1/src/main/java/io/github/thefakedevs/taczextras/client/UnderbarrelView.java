package io.github.thefakedevs.taczextras.client;

import com.atsuishio.superbwarfare.init.ModItems;
import com.atsuishio.superbwarfare.resource.gun.GunResource;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.model.BedrockGunModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import io.github.thefakedevs.taczextras.TaczExtras;
import io.github.thefakedevs.taczextras.client.particle.ImpactDustParticle;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel.Launcher;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel.Mount;
import io.github.thefakedevs.taczextras.network.UnderbarrelMotion;
import io.github.thefakedevs.taczextras.network.UnderbarrelMotion.Action;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.renderer.GeoRenderer;

@EventBusSubscriber(modid = TaczExtras.MOD_ID, value = Dist.CLIENT)
public final class UnderbarrelView {
    private static final float UNIT = 1f / 16;
    private static final int KICK_TICKS = 8;
    private static UnderbarrelMotion motion;
    private static Mount motionMount;
    private static int started;

    private UnderbarrelView() {}

    public static void receive(UnderbarrelMotion message) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (message.action() == Action.CANCEL) {
            if (motion != null && motion.action() == Action.LOAD && motion.slot() == message.slot()) motion = null;
        } else if (Underbarrel.onFoot(player) && message.slot() == player.getInventory().selected) {
            Mount mount = Underbarrel.mount(player.getMainHandItem());
            if (mount == null) return;
            motion = message;
            motionMount = mount;
            started = player.tickCount;
            if (message.action() == Action.FIRE) {
                UnderbarrelClient.confirmFire(player);
                var forward = player.getLookAngle();
                var right = forward.cross(player.getUpVector(1));
                var muzzle = player.getEyePosition().add(forward.scale(1.45)).add(right.scale(.16))
                        .add(player.getUpVector(1).scale(-.25));
                ImpactDustParticle.spawnMuzzleSmoke(Minecraft.getInstance(), muzzle, right.scale(.015).add(0, .009, 0));
            }
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        UnderbarrelSight.tick(player);
        if (motion == null) return;
        int duration = motion.action() == Action.LOAD ? Underbarrel.RELOAD_TICKS : KICK_TICKS;
        if (!Underbarrel.onFoot(player) || player.tickCount < started || player.tickCount - started >= duration
                || player.getInventory().selected != motion.slot() || Underbarrel.mount(player.getMainHandItem()) != motionMount) {
            motion = null;
        }
    }

    private static boolean loading() {
        if (motion == null || motion.action() != Action.LOAD) return false;
        var client = Minecraft.getInstance();
        return Underbarrel.onFoot(client.player) && client.options.getCameraType().isFirstPerson()
                && client.player.getInventory().selected == motion.slot()
                && Underbarrel.mount(client.player.getMainHandItem()) == motionMount;
    }

    public static float aimWeight(float partialTick) {
        if (!loading()) return 1;
        float time = Minecraft.getInstance().player.tickCount - started + partialTick;
        return 1 - ease(time, 0, 5) + ease(time, Underbarrel.RELOAD_TICKS - 5, Underbarrel.RELOAD_TICKS);
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        if (!loading()) return;
        var client = Minecraft.getInstance();
        if (!client.options.bobView().get() || event.getCamera().getEntity() != client.player) return;
        var key = UnderbarrelReload.sample(motionMount.launcher, client.player.tickCount - started + (float) event.getPartialTick());
        event.setRoll(event.getRoll() + key.cameraRoll());
        event.setPitch(event.getPitch() + key.cameraPitch());
    }

    /** Poses the rifle and returns how far its sliding fore-end has travelled in model units. */
    public static float pose(BedrockGunModel model, Mount mount, PoseStack stack, MultiBufferSource buffers, int light) {
        var client = Minecraft.getInstance();
        BedrockPart gun = model.getNode(mount == Mount.AK74M ? "ak74_default" : "root");
        BedrockPart hand = model.getNode("lefthand");
        if (client.player == null || gun == null || hand == null || hand.getParent() == null) return 0;
        Vector3f grip = new Vector3f();
        for (BedrockPart part = model.getNode("grip_pos"); part != gun; part = part.getParent()) {
            if (part == null) return 0;
            grip.add(part.x, part.y, part.z);
        }

        // TaCZ clears these per-frame animation offsets when it finishes rendering the gun.
        // Bring the supporting arm under the launcher instead of through the handguard.
        // Fade the correction out as soon as TaCZ moves this hand to the magazine or bolt.
        float support = switch (mount) {
            case AK74M -> supportWeight(hand, 7.675f, 12.5f, -10.875f);
            case AK12 -> supportWeight(hand, 7.3f, 11.325f, -6.025f);
            case M4A1, MK18 -> supportWeight(hand, 8.4187f, 11.62f, -14.02f);
            case M16A4 -> supportWeight(hand, 8.025f, 11.85f, -4.95f);
            case URGI -> supportWeight(hand, 8.1687f, 11.37f, -14.02f);
        };
        boolean sliding = mount.launcher == Launcher.M203;
        BedrockPart parent = hand.getParent();
        float targetX = sliding ? 2.06f : 1.675f;
        float targetY = sliding ? 3.13f : 2.709f;
        float targetZ = sliding ? -1.72f : 3.366f;
        hand.offsetX = Mth.lerp(support, hand.offsetX, (grip.x + targetX - parent.x - hand.x) * UNIT);
        hand.offsetY = Mth.lerp(support, hand.offsetY, (grip.y + targetY - parent.y - hand.y) * UNIT);
        hand.offsetZ = Mth.lerp(support, hand.offsetZ, (grip.z + targetZ - parent.z - hand.z) * UNIT);
        if (motion == null || motionMount != mount || !Underbarrel.onFoot(client.player)
                || client.player.getInventory().selected != motion.slot()) return 0;
        float time = client.player.tickCount - started + client.getTimer().getGameTimeDeltaPartialTick(false);
        if (motion.action() == Action.FIRE) {
            float kick = ease(time, 0, 1.2f) * (1 - ease(time, 1.2f, KICK_TICKS));
            gun.offsetZ += kick * 1.15f * UNIT;
            gun.additionalQuaternion.rotateX(-kick * .079f).rotateZ(-kick * .035f);
            return 0;
        }

        var key = UnderbarrelReload.sample(mount.launcher, time);
        gun.offsetX += key.x() * UNIT;
        gun.offsetY += key.y() * UNIT;
        gun.offsetZ += key.z() * UNIT;
        Quaternionf turn = new Quaternionf().rotationYXZ(key.yaw() * Mth.DEG_TO_RAD,
                key.pitch() * Mth.DEG_TO_RAD, key.roll() * Mth.DEG_TO_RAD);
        gun.additionalQuaternion.mul(turn);

        // Work in the same model space as the actual grip mount. X points left, Y down, Z back.
        float travel = sliding ? 5.2f * (ease(time, 4, 10.5f) - ease(time, 36, 43)) : 0;
        hand.offsetZ -= travel * UNIT;
        float present = sliding ? ease(time, 14, 25) : ease(time, 9.5f, 26.5f);
        float insert = sliding ? ease(time, 25, 30) : .28f * ease(time, 26, 29) + .72f * ease(time, 29.5f, 33);
        float approach = 1 - present;
        float arc = 4 * present * approach;
        // The GP round enters at the muzzle. The M203 round enters the gap behind the open sleeve.
        Vector3f round = sliding ? grip.add(0, 1.85f, -1.35f - 4.35f * insert) : grip.add(0, 1.63f, -9.935f + 4.55f * insert);
        round.rotate(turn);
        if (sliding) round.add(4 * approach + 3.6f * arc, 16 * approach + .95f * arc, 7 * approach);
        else round.add(5 * approach + 3.2f * arc, 19 * approach - 1.4f * arc, 12 * approach - 2.4f * arc);
        Quaternionf aim = new Quaternionf(turn).rotateY(-.78f * approach + .20f * arc)
                .rotateX(-.56f * approach - .38f * arc);
        if (sliding ? time >= 14 && time < 30 : time >= 9.5f && time < 33) {
            stack.pushPose();
            transformTo(stack, gun);
            Vector3f local = turn.transformInverse(new Vector3f(round));
            stack.translate(local.x * UNIT, local.y * UNIT, local.z * UNIT);
            stack.mulPose(new Quaternionf(turn).conjugate().mul(aim));
            drawM79Round(stack, buffers, light);
            stack.popPose();
        }

        float reach = sliding ? ease(time, 9, 14) * (1 - ease(time, 31, 36))
                : ease(time, 1, 8.5f) * (1 - ease(time, 37, 45.5f));
        float release = sliding ? ease(time, 30, 34) : ease(time, 33.5f, 39.5f);
        Vector3f palm = new Vector3f(round).add(2.25f + release * 1.45f, 1.7f + .44f * arc + release * 4,
                sliding ? .35f + 1.45f * insert : -.55f - insert);
        turn.transformInverse(palm);
        hand.offsetX = Mth.lerp(reach, hand.offsetX, (palm.x - parent.x - hand.x) * UNIT);
        hand.offsetY = Mth.lerp(reach, hand.offsetY, (palm.y - parent.y - hand.y) * UNIT);
        hand.offsetZ = Mth.lerp(reach, hand.offsetZ, (palm.z - parent.z - hand.z) * UNIT);
        Quaternionf arm = new Quaternionf(turn).conjugate().rotateZYX(
                3.92f - .20f * approach + .21f * release, -.66f - .11f * arc, 1.44f + .19f * insert);
        hand.additionalQuaternion.slerp(arm, reach);
        hand.yScale = Mth.lerp(reach, hand.yScale, 1.86f);
        return travel;
    }

    // Positions of lefthand in each TaCZ static_idle animation, converted to renderer axes.
    private static float supportWeight(BedrockPart hand, float x, float y, float z) {
        float distance = Vector3f.distance(hand.offsetX, hand.offsetY, hand.offsetZ, x * UNIT, y * UNIT, z * UNIT);
        return 1 - ease(distance, .25f * UNIT, 3 * UNIT);
    }

    private static void drawM79Round(PoseStack stack, MultiBufferSource buffers, int light) {
        var m79 = ModItems.M_79.get();
        var resources = GunResource.getDefault(m79).getModel();
        var model = GeckoLibCache.getBakedModels().get(resources.model);
        if (model == null || !(IClientItemExtensions.of(m79).getCustomRenderer() instanceof GeoRenderer<?> renderer)) {
            return;
        }
        var round = model.getBone("bullet").orElse(null);
        if (round == null) return;

        // Center the cartridge on the support hand. Read the M79's head and case in bind
        // pose so an empty launcher in another slot cannot hide or animate these parts.
        stack.translate(.007f * UNIT, -1.266f * UNIT, -4.535f * UNIT);
        var vertices = buffers.getBuffer(RenderType.entityCutoutNoCull(resources.texture));
        for (var part : round.getChildBones()) {
            for (var cube : part.getCubes()) {
                stack.pushPose();
                renderer.renderCube(stack, cube, vertices, light, OverlayTexture.NO_OVERLAY, -1);
                stack.popPose();
            }
        }
    }

    private static void transformTo(PoseStack stack, BedrockPart node) {
        if (node.getParent() != null) transformTo(stack, node.getParent());
        node.translateAndRotateAndScale(stack);
    }

    private static float ease(float time, float start, float end) {
        float x = Mth.clamp((time - start) / (end - start), 0, 1);
        return x * x * (3 - 2 * x);
    }
}

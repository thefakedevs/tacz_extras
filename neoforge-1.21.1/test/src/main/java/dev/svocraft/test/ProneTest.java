package dev.svocraft.test;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.thefakedevs.taczextras.client.BodyDebug;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody;
import io.github.thefakedevs.taczextras.gameplay.body.StandingBody;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import team.creative.playerrevive.server.PlayerReviveServer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Local demo only. Measure each skin cube in the player's actual render space. */
public final class ProneTest {
    private static final boolean CAPTURE = Boolean.getBoolean("svo.prone.capture");
    private static final boolean STANDING_ONLY = Boolean.getBoolean("svo.standing.only");
    private static final boolean MOTION_ONLY = Boolean.getBoolean("svo.motion.sample");
    private static final boolean GAIT_LOG = Boolean.getBoolean("svo.gait.log");
    private static final int LAST = 39;
    private static float partial;
    private static int sampledTick;
    private static PlayerBody renderBody;
    private static final Map<String, int[]> motionSamples = new java.util.TreeMap<>();
    public static boolean upright;
    private static final Map<ModelPart,String> parts = new IdentityHashMap<>();
    private static final Map<String,Integer> covered = new HashMap<>(), contained = new HashMap<>();
    private static final Matrix4f root = new Matrix4f();
    public static boolean measuring, viewing, overhead;
    private static volatile int stage, ready;
    private static int turns;
    private static int serverSteps;
    private static double minFoot, maxFoot;
    private static String pending;

    private static boolean movingSample() {
        return stage == 23 || stage == 24 || stage == 26 || stage == 27 || stage == 31 || stage == 32;
    }

    private static boolean travel() {
        return stage == 29 || stage == 30;
    }

    private static boolean crawlingSample() {
        return stage >= 35 && stage <= 38;
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener(ProneTest::begin);
        NeoForge.EVENT_BUS.addListener(ProneTest::end);
        NeoForge.EVENT_BUS.addListener(ProneTest::frame);
    }

    // Replay the SBW turn from the shooter's perspective. RemotePlayer receives
    // look updates, never the local mouse callback that SBW uses on the owner's screen.
    static void checkObserver(Minecraft mc) {
        var target = new net.minecraft.client.player.RemotePlayer(mc.level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "RemoteTarget"));
        target.moveTo(.5, -60, .5, 0, 0);
        target.setOldPosAndRot();
        target.setForcedPose(Pose.SWIMMING);
        target.setPose(Pose.SWIMMING);
        target.getInventory().setItem(0, new ItemStack(com.atsuishio.superbwarfare.init.ModItems.AK_47.get()));
        target.yBodyRot = target.yBodyRotO = -50;
        target.yHeadRot = target.yHeadRotO = 0;
        target.lerpTo(.5, -60, .5, -90, 0, 3);
        target.lerpHeadTo(-90, 3);
        for (int i = 0; i < 20; i++) target.tick();
        var body = PlayerBody.forHits(target);
        if (body == null || body.stance() != PlayerBody.Stance.SBW || body.standing()
                || Math.abs(net.minecraft.util.Mth.wrapDegrees(body.yaw() + 50)) > .1
                || Math.abs(net.minecraft.util.Mth.wrapDegrees(target.yHeadRot + 90)) > .1)
            throw new AssertionError("Remote SBW direction head=" + target.yHeadRot + " torso=" + target.yBodyRot
                    + " pose=" + target.getPose() + " zones=" + (body == null ? null : body.yaw()));
        System.out.println("EXTRAS PASS SBW observer head=" + target.yHeadRot
                + " torso=" + target.yBodyRot + " zones=" + body.yaw());
    }

    private static void begin(RenderPlayerEvent.Pre e) {
        if (e.getEntity() != Minecraft.getInstance().player) return;
        if (pending == null && !((movingSample() || crawlingSample())
                && elapsed > 15 && sampledTick != e.getEntity().tickCount)) return;
        sampledTick = e.getEntity().tickCount;
        partial = e.getPartialTick();
        renderBody = PlayerBody.forHits(e.getEntity(), partial);
        if (MOTION_ONLY && pending != null) {
            var actor = e.getEntity();
            System.out.printf(Locale.ROOT,"PRONE CLOCK %s %.3f phase=%.3f aim=%.3f sprint=%s%n",
                    pending, elapsed + partial,
                    StandingBody.gait(actor).phase(actor, partial),
                    com.tacz.guns.api.entity.IGunOperator.fromLivingEntity(actor).getSynAimingProgress(),
                    actor.isSprinting());
        }
        parts.clear();
        var m = e.getRenderer().getModel();
        parts.put(m.head, "head");
        parts.put(m.body, "body");
        parts.put(m.leftLeg, "left leg");
        parts.put(m.rightLeg, "right leg");
        parts.put(m.leftArm, "left arm");
        parts.put(m.rightArm, "right arm");
        root.set(e.getPoseStack().last().pose()).invert();
        measuring = true;
    }

    private static void end(RenderPlayerEvent.Post e) {
        if (e.getEntity() != Minecraft.getInstance().player) return;
        measuring = false;
        if (!viewing || !CAPTURE) return;
        if (!Minecraft.getInstance().getEntityRenderDispatcher().shouldRenderHitBoxes()) BodyDebug.draw(e);
    }

    private static String firstMismatch;

    public static void measure(ModelPart part, PoseStack stack, List<ModelPart.Cube> cubes) {
        String name = parts.remove(part);
        if (name == null || cubes.isEmpty()) return;
        var matrix = new Matrix4f(root).mul(stack.last().pose());
        if (GAIT_LOG) {
            var actor = Minecraft.getInstance().player;
            System.out.printf(Locale.ROOT, "GAIT %d %d %.4f %d %.3f %.3f %s %.5f,%.5f,%.5f %.5f,%.5f,%.5f %.5f,%.5f,%.5f %.5f,%.5f,%.5f%n",
                    stage,elapsed,partial,actor.tickCount,actor.walkAnimation.position(partial),
                    actor.walkAnimation.speed(partial),name.replace(" ","_"),matrix.m00(),matrix.m01(),matrix.m02(),
                    matrix.m10(),matrix.m11(),matrix.m12(),matrix.m20(),matrix.m21(),matrix.m22(),
                    matrix.m30(),matrix.m31(),matrix.m32());
        }
        if ((upright || stage >= 34) && pending != null && pending.endsWith("-side")) {
            var skin = cubes.getFirst();
            Vector3f centre = matrix.transformPosition(new Vector3f(skin.minX + skin.maxX,
                    skin.minY + skin.maxY, skin.minZ + skin.maxZ).mul(1f / 32f));
            System.out.printf(Locale.ROOT, "PRONE STAND %s %s %.5f,%.5f,%.5f %.5f,%.5f,%.5f %.5f,%.5f,%.5f %.5f,%.5f,%.5f %.5f,%.5f,%.5f%n",
                    pending,name.replace(" ","_"),centre.x,centre.y,centre.z,matrix.m00(),matrix.m01(),matrix.m02(),
                    matrix.m10(),matrix.m11(),matrix.m12(),matrix.m20(),matrix.m21(),matrix.m22(),
                    matrix.m30(),matrix.m31(),matrix.m32());
        }
        if (pending == null || pending.endsWith("-side")) {
            var skin = cubes.getFirst();
            var body = renderBody;
            if (body == null) throw new AssertionError("No body on client for " + pending);
            int matched = 0, insideSkin = 0;
            var box = body.boxes().get(switch (name) {
                case "head" -> 0; case "body" -> 1; case "right arm" -> 2; case "left arm" -> 3;
                case "right leg" -> 4; case "left leg" -> 5;
                default -> throw new AssertionError("Unexpected skin part");
            });
            var inverse = new Matrix4f(matrix).invert();
            var rotation = box.rotation();
            for (int x = 1; x <= 9; x += 2) for (int y = 1; y <= 9; y += 2) for (int z = 1; z <= 9; z += 2) {
                var point = matrix.transformPosition(new Vector3f(
                        skin.minX + (skin.maxX - skin.minX) * x / 10f,
                        skin.minY + (skin.maxY - skin.minY) * y / 10f,
                        skin.minZ + (skin.maxZ - skin.minZ) * z / 10f).mul(1f / 16f));
                var v = new net.minecraft.world.phys.Vec3(point.x, point.y, point.z);
                var hit = body.clip(net.minecraft.world.phys.Vec3.ZERO, v, v, 0);
                if (hit != null) matched++;
                var reverse = new Vector3f((float) box.bounds.getXsize() * (x - 5) / 10f,
                        (float) box.bounds.getYsize() * (y - 5) / 10f, (float) box.bounds.getZsize() * (z - 5) / 10f);
                rotation.transform(reverse);
                reverse.add((float) box.centre.x, (float) box.centre.y, (float) box.centre.z);
                reverse.rotateY((float) Math.toRadians(-body.yaw()));
                inverse.transformPosition(reverse).mul(16);
                if (reverse.x >= skin.minX && reverse.x <= skin.maxX && reverse.y >= skin.minY
                        && reverse.y <= skin.maxY && reverse.z >= skin.minZ && reverse.z <= skin.maxZ) insideSkin++;
            }
            if (movingSample() || crawlingSample()) {
                var totals = motionSamples.computeIfAbsent(label() + " " + name, key -> new int[3]);
                totals[0] += matched;
                totals[1] += insideSkin;
                totals[2] += 125;
                if (GAIT_LOG) {
                    var actor = Minecraft.getInstance().player;
                    var gait = StandingBody.gait(actor);
                    Vector3f mid = matrix.transformPosition(new Vector3f(skin.minX + skin.maxX,
                            skin.minY + skin.maxY, skin.minZ + skin.maxZ).mul(1f / 32f));
                    System.out.printf(Locale.ROOT,"CHECKM %d %.3f %.3f %s %d %d %.4f,%.4f,%.4f %.4f,%.4f,%.4f%n",
                            stage,elapsed+partial,gait.phase(actor, partial),name.replace(" ","_"),matched,insideSkin,
                            mid.x,mid.y,mid.z, matrix.m30(),matrix.m31(),matrix.m32());
                }
            }
            if (pending == null) return;
            covered.put(pending + name, matched);
            contained.put(pending + name, insideSkin);
            if (GAIT_LOG && (matched < 120 || insideSkin < 120))
                System.out.println("PRONE DEVIATION " + pending + " " + name + " model=" + matched + " collider=" + insideSkin);
            if (!movingSample() && !crawlingSample() && !travel() && (matched < 120 || insideSkin < 120)) {
                var actor = Minecraft.getInstance().player;
                var message = pending + " " + name + " model=" + matched + " collider=" + insideSkin
                        + " view=" + actor.getYRot() + " head=" + actor.yHeadRot + " torso=" + actor.yBodyRot
                        + " zones=" + body.yaw() + " stance=" + body.stance();
                System.out.println("PRONE MISMATCH " + message);
                if (firstMismatch == null) firstMismatch = message;
            }
            System.out.printf(Locale.ROOT, "PRONE MODEL %s %s %d/125 axes=%.4f,%.4f,%.4f/%.4f,%.4f,%.4f/%.4f,%.4f,%.4f%n",
                    pending, name, matched, matrix.m00(),matrix.m01(),matrix.m02(),matrix.m10(),matrix.m11(),matrix.m12(),
                    matrix.m20(),matrix.m21(),matrix.m22());
        }
        Vector3f lo = new Vector3f(Float.MAX_VALUE), hi = new Vector3f(-Float.MAX_VALUE);
        for (var c : cubes) for (int i=0; i<8; i++) {
            Vector3f v = new Vector3f((i&1)==0 ? c.minX : c.maxX, (i&2)==0 ? c.minY : c.maxY,
                    (i&4)==0 ? c.minZ : c.maxZ).mul(1f/16f);
            matrix.transformPosition(v);
            lo.min(v);
            hi.max(v);
        }
        System.out.printf(Locale.ROOT,"PRONE CUBE %s %s x=%.3f..%.3f y=%.3f..%.3f z=%.3f..%.3f%n",
                pending, name,lo.x,hi.x,lo.y,hi.y,lo.z,hi.z);
    }

    private static void frame(RenderFrameEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (pending == null || mc.player == null || !mc.isDemo() || !mc.hasSingleplayerServer()) return;
        System.out.println("PRONE VIEW " + pending + " pose=" + mc.player.getPose() + " yaw=" + mc.player.yBodyRot
                + " pitch=" + mc.player.getXRot() + " position=" + mc.player.position());
        if (CAPTURE) {
            try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(Path.of("prone-" + pending + ".png"));
            } catch (IOException ex) {
                throw new AssertionError(ex);
            }
        }
        pending = null;
        measuring = false;
    }

    static void client(Minecraft mc, int ticks) {
        mc.options.hideGui = true;
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.getToasts().clear();
        if (!mc.isWindowActive()) mc.setWindowActive(true);
        viewing = true;
        if (ticks == 1) stage = MOTION_ONLY ? 23 : STANDING_ONLY ? 14 : 1;
        if (ready != stage) return;
        upright = stage >= 14 && stage < 34;
        if (upright) {
            mc.player.setForcedPose(null);
            mc.player.setPose(Pose.STANDING);
            if (stage == 21 || stage == 22 || stage == 25) {
                mc.player.yBodyRot = mc.player.yBodyRotO = 0;
                mc.player.yHeadRot = mc.player.yHeadRotO = 40;
            }
            if (movingSample()) {
                mc.player.walkAnimation.update(.7f, 1);
            }
            if (stage == 27 || stage == 32) mc.player.setSprinting(true);
            if (stage == 28 || stage == 33) mc.player.setSprinting(false);
            // These cases inject walk state after the player tick to sample the renderer
            // without moving the test ground. The two travel cases below use normal game ticks.
            if (movingSample())
                StandingBody.gait(mc.player).tick(mc.player);
        } else if (stage < 3 || stage >= 7) {
            mc.player.setForcedPose(Pose.SWIMMING);
            mc.player.setPose(Pose.SWIMMING);
        }
        int n = ++elapsed;
        if (crawlingSample()) mc.player.setDeltaMovement(0, 0, .055);
        if (travel()) {
            if (n >= 8 && n <= 45) mc.player.setDeltaMovement(0, 0, .18);
            if (MOTION_ONLY && n % 5 == 0) System.out.printf(Locale.ROOT,
                    "STEP owner %d %d %.3f %.3f %.3f%n", stage, n, mc.player.getZ(),
                    mc.player.walkAnimation.speed(), mc.player.walkAnimation.position());
        }
        if (stage == 6) {
            mc.player.setForcedPose(Pose.SWIMMING);
            mc.player.setPose(Pose.SWIMMING);
            mc.player.setYRot(Math.min(360, n * 6));
            if (n > 85 && verified == 6) {
                elapsed = 0;
                stage = 7;
            }
            if (n > 140) throw new AssertionError("Server missed free turn in 1x1 tunnel");
            return;
        }
        if (stage == 5) {
            if (n > 18 && verified == stage) {
                if (PlayerBody.isProne(mc.player)) throw new AssertionError("Client stuck prone after revival");
                elapsed = 0;
                stage = 6;
            }
            return;
        }
        if (n == 36) {
            if (mc.player.getPose() != (upright ? Pose.STANDING : Pose.SWIMMING)) throw new AssertionError("Wrong pose " + label());
            overhead = false;
            pending = label() + "-side";
        }
        if (n == 48) {
            overhead = true;
            pending = label() + (upright ? "-front" : "-top");
        }
        if (n > 54 && pending == null && verified == stage) {
            if (stage == 13) {
                if (firstMismatch != null) throw new AssertionError(firstMismatch);
                if (covered.size() != 66) throw new AssertionError("Missing visual samples " + covered.keySet());
                System.out.println("PRONE PASS renderer skin=" + covered.values().stream().mapToInt(Integer::intValue).sum()
                        + "/8250 shape=" + contained.values().stream().mapToInt(Integer::intValue).sum() + "/8250");
            }
            if (stage == LAST) {
                verifyCoverage();
                System.out.println("PRONE DONE");
                mc.stop();
                return;
            }
            if (stage == 2) {
                mc.player.setForcedPose(null);
                mc.player.setPose(Pose.STANDING);
            }
            elapsed = 0;
            stage++;
        }
    }

    private static void verifyCoverage() {
        if (firstMismatch != null) throw new AssertionError(firstMismatch);
        int scenes = LAST - (MOTION_ONLY ? 22 : STANDING_ONLY ? 13 : 2);
        if (covered.size() != scenes * 6 || !covered.keySet().equals(contained.keySet()))
            throw new AssertionError("Missing visual samples " + covered.keySet());
        int skin = covered.values().stream().mapToInt(Integer::intValue).sum();
        int shape = contained.values().stream().mapToInt(Integer::intValue).sum();
        int tested = scenes * 6 * 125;
        if (Math.min(skin, shape) < .95 * tested) throw new AssertionError("Inaccurate pose " + skin + "/" + shape);
        System.out.println("PRONE PASS all-views scenes=" + scenes + " skin=" + skin + "/" + tested + " shape=" + shape + "/" + tested);
        int[] sum = new int[3];
        if (motionSamples.size() != 10 * 6) throw new AssertionError("Missing movement " + motionSamples.keySet());
        motionSamples.forEach((name, v) -> {
            System.out.println("PRONE GAIT " + name + " " + v[0] + " " + v[1] + " " + v[2]);
            if (v[2] < 8 * 125 || Math.min(v[0], v[1]) < .75 * v[2])
                throw new AssertionError("Movement " + name + " " + java.util.Arrays.toString(v));
            for (int i = 0; i < sum.length; i++) sum[i] += v[i];
        });
        if (Math.min(sum[0], sum[1]) < .93 * sum[2]) throw new AssertionError("Poor overall motion coverage");
        System.out.println("PRONE PASS motion samples=" + sum[2]/750 + " skin=" + sum[0] + "/" + sum[2]
                + " shape=" + sum[1] + "/" + sum[2]);
    }

    private static int elapsed;
    private static volatile int verified;
    private static int stageTick;
    private static String label() {
        return switch (stage) {
            case 1 -> "empty"; case 2 -> "armed"; case 3 -> "wounded"; case 4 -> "wounded-armed";
            case 7 -> "pistol"; case 8 -> "sbw"; case 9 -> "aim"; case 10 -> "item";
            case 11 -> "front"; case 12 -> "heels"; case 13 -> "turn";
            case 14 -> "standing"; case 15 -> "standing-armed"; case 16 -> "standing-pistol";
            case 17 -> "standing-sbw"; case 18 -> "standing-aim"; case 19 -> "standing-sbw-aim";
            case 20 -> "standing-item";
            case 21 -> "standing-armed-turn"; case 22 -> "standing-sbw-turn";
            case 23 -> "standing-walk"; case 24 -> "standing-armed-walk";
            case 25 -> "standing-turn"; case 26 -> "standing-sbw-walk";
            case 27 -> "standing-armed-sprint"; case 28 -> "standing-ads";
            case 29 -> "standing-stride"; case 30 -> "standing-armed-stride";
            case 31 -> "standing-pistol-walk"; case 32 -> "standing-pistol-sprint";
            case 33 -> "standing-pistol-ads"; case 34 -> "lie-ads";
            case 35 -> "crawl-armed"; case 36 -> "crawl";
            case 37 -> "crawl-pistol"; case 38 -> "crawl-sbw"; case 39 -> "lie-pistol-ads";
            default -> "unknown";
        };
    }

    private static void tunnel(ServerPlayer p, boolean build) {
        var block = (build ? Blocks.STONE : Blocks.AIR).defaultBlockState();
        for (int z = -2; z <= 2; z++) {
            p.serverLevel().setBlockAndUpdate(new BlockPos(-1, -60, z), block);
            p.serverLevel().setBlockAndUpdate(new BlockPos(1, -60, z), block);
            p.serverLevel().setBlockAndUpdate(new BlockPos(0, -59, z), block);
        }
    }

    static void server(ServerPlayer p, int tick) {
        var world = p.serverLevel();
        if (tick > 3200) throw new AssertionError("Prone test timeout");
        if (stage == 6) {
            if (ready != 6) {
                p.setForcedPose(Pose.SWIMMING);
                p.setPose(Pose.SWIMMING);
                p.connection.teleport(.5, -60, .5, 0, 0);
                p.getInventory().setItem(0, ItemStack.EMPTY);
                tunnel(p, true);
                ready = 6;
            }
            float yaw = net.minecraft.util.Mth.positiveModulo(p.getYRot(), 360);
            float torso = net.minecraft.util.Mth.positiveModulo(p.yBodyRot, 360);
            if (yaw > 70 && yaw < 115) turns |= 1;
            if (yaw > 160 && yaw < 205) turns |= 2;
            if (yaw > 250 && yaw < 295) turns |= 4;
            if (torso > 70 && torso < 115) turns |= 8;
            if (torso > 160 && torso < 205) turns |= 16;
            if (torso > 250 && torso < 295) turns |= 32;
            if (turns == 63 && (yaw < 5 || yaw > 355) && verified != 6) {
                if (Math.abs(p.getX() - .5) > .001 || Math.abs(p.getZ() - .5) > .001 || !PlayerBody.isProne(p))
                    throw new AssertionError("Moved out of the tunnel");
                System.out.println("PRONE PASS free 360 turn in 1x1 tunnel, vanilla view and body");
                verified = 6;
            }
            return;
        }
        if (stage == 7 && ready == 6) tunnel(p, false);
        if (tick == 2) {
            team.creative.playerrevive.PlayerRevive.CONFIG.bleedInSingleplayer = true;
            p.server.setDifficulty(Difficulty.PEACEFUL, true);
            world.setDayTime(6000);
            world.setWeatherParameters(12000,0,false,false);
            for (int x=-4; x<=5; x++) for (int z=-8; z<=8; z++) {
                world.setBlockAndUpdate(new BlockPos(x,-61,z), (z==0 ? Blocks.POLISHED_ANDESITE :
                        z%2==0 ? Blocks.SMOOTH_STONE : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState());
                for (int y=-60; y<=-56; y++)
                    world.setBlockAndUpdate(new BlockPos(x,y,z),(x==-4 ? (y==-60 ? Blocks.GRAY_CONCRETE :
                            Blocks.CYAN_TERRACOTTA) : Blocks.AIR).defaultBlockState());
            }
        }
        if (stage != ready) {
            p.connection.teleport(.5,-60,.5,0,0);
            p.setYHeadRot(0);
            // Keep the torso direction left by the real turn when sampling the next weapons.
            if (stage < 7 || stage > 13) p.setYBodyRot(0);
            if (stage >= 14) {
                if (stage == 14) for (int i = -3; i <= 3; i++)
                    world.setBlockAndUpdate(new BlockPos(-1,-60,i), Blocks.AIR.defaultBlockState());
                p.setForcedPose(stage >= 34 ? Pose.SWIMMING : null);
                p.setPose(stage >= 34 ? Pose.SWIMMING : Pose.STANDING);
                p.getInventory().setItem(0, switch (stage) {
                    case 14, 23, 25, 29, 36 -> ItemStack.EMPTY;
                    case 15, 18, 21, 24, 27, 28, 30, 34, 35 -> GunItemBuilder.create().setId(ResourceLocation.parse("tacz:ak74m"))
                            .setFireMode(FireMode.AUTO).build(p.registryAccess());
                    case 16, 31, 32, 33, 37, 39 -> GunItemBuilder.create().setId(ResourceLocation.parse("tacz:glock_17"))
                            .setFireMode(FireMode.SEMI).build(p.registryAccess());
                    case 17, 19, 22, 26, 38 -> new ItemStack(com.atsuishio.superbwarfare.init.ModItems.AK_47.get());
                    case 20 -> new ItemStack(net.minecraft.world.item.Items.BREAD);
                    default -> throw new AssertionError("Unexpected standing stage");
                });
                if (stage == 18 || stage == 19) p.connection.teleport(.5,-60,.5,0,-22);
                if (stage == 35) com.tacz.guns.api.entity.IGunOperator.fromLivingEntity(p).aim(false);
                if (travel()) {
                    if (stage == 29) com.tacz.guns.api.entity.IGunOperator.fromLivingEntity(p).aim(false);
                    serverSteps = 0;
                    minFoot = Double.POSITIVE_INFINITY;
                    maxFoot = Double.NEGATIVE_INFINITY;
                    p.connection.teleport(.5,-60,-5.5,0,0);
                }
            } else if (stage <= 2) {
                p.setForcedPose(Pose.SWIMMING);
                p.setPose(Pose.SWIMMING);
                p.getInventory().setItem(0,stage==1 ? ItemStack.EMPTY :
                        GunItemBuilder.create().setId(ResourceLocation.parse("tacz:ak74m"))
                                .setFireMode(FireMode.AUTO).build(p.registryAccess()));
            } else if (stage == 3) {
                p.setForcedPose(null);
                p.setPose(Pose.STANDING);
                p.getInventory().setItem(0, ItemStack.EMPTY);
                PlayerReviveServer.startBleeding(p,p.damageSources().generic());
                if (!PlayerBody.isProne(p)) throw new AssertionError("Wrong pose on knock-out");
            } else if (stage == 4) {
                p.getInventory().setItem(0, GunItemBuilder.create().setId(ResourceLocation.parse("tacz:ak74m"))
                        .setFireMode(FireMode.AUTO).build(p.registryAccess()));
            } else if (stage == 5) {
                PlayerReviveServer.revive(p);
            } else {
                p.setForcedPose(Pose.SWIMMING);
                p.setPose(Pose.SWIMMING);
                p.getInventory().setItem(0, switch (stage) {
                    case 7 -> GunItemBuilder.create().setId(ResourceLocation.parse("tacz:glock_17"))
                            .setFireMode(FireMode.SEMI).build(p.registryAccess());
                    case 8 -> new ItemStack(com.atsuishio.superbwarfare.init.ModItems.AK_47.get());
                    case 9 -> GunItemBuilder.create().setId(ResourceLocation.parse("tacz:ak74m"))
                            .setFireMode(FireMode.AUTO).build(p.registryAccess());
                    case 10 -> new ItemStack(net.minecraft.world.item.Items.BREAD);
                    case 11, 12 -> ItemStack.EMPTY;
                    case 13 -> GunItemBuilder.create().setId(ResourceLocation.parse("tacz:ak74m"))
                            .setFireMode(FireMode.AUTO).build(p.registryAccess());
                    default -> throw new AssertionError("Unexpected capture stage");
                });
                if (stage == 8 || stage == 10) p.connection.teleport(.5,-60,.5,-90,0);
                if (stage == 9) p.connection.teleport(.5, -60,.5,0,-22);
                if (stage >= 11) {
                    for (int i = -2; i <= 2; i++) {
                        world.setBlockAndUpdate(new BlockPos(i,-60,2), stage == 11 ? Blocks.BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState());
                        world.setBlockAndUpdate(new BlockPos(i,-60,-2), stage == 12 ? Blocks.BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState());
                        if (stage == 13) world.setBlockAndUpdate(new BlockPos(-1,-60,i), Blocks.BRICKS.defaultBlockState());
                    }
                    if (stage < 13) {
                        p.setOnGround(true);
                        p.move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(0,0,stage == 11 ? 2 : -2));
                        p.connection.teleport(p.getX(),p.getY(),p.getZ(),0,0);
                    } else {
                        p.connection.teleport(.5,-60,.5,90,0);
                    }
                }
            }
            p.inventoryMenu.broadcastChanges();
            stageTick = tick;
            ready = stage;
        }
        if ((stage > 0 && stage < 14 && (stage < 3 || stage >= 7)) || stage >= 34) p.setForcedPose(Pose.SWIMMING);
        if ((stage == 28 || stage == 33 || stage == 34 || stage == 39) && tick - stageTick > 4)
            com.tacz.guns.api.entity.IGunOperator.fromLivingEntity(p).aim(true);
        if (travel()) {
            var gait = StandingBody.gait(p);
            if (gait.speed(p) > .05f) {
                serverSteps++;
                var body = PlayerBody.forHits(p);
                double foot = body.boxes().get(4).centre.z - body.boxes().get(5).centre.z;
                minFoot = Math.min(minFoot, foot);
                maxFoot = Math.max(maxFoot, foot);
            }
            if (MOTION_ONLY && (tick - stageTick) % 5 == 0) System.out.printf(Locale.ROOT,
                    "STEP host %d %d %.3f %.3f %.3f%n", stage, tick - stageTick, p.getZ(),
                    p.walkAnimation.speed(), p.walkAnimation.position());
            if (tick - stageTick == 50) {
                System.out.printf(Locale.ROOT,"PRONE TRAVEL %s distance=%.3f movingTicks=%d stride=%.3f..%.3f%n",
                        label(),p.getZ()+5.5,serverSteps,minFoot,maxFoot);
                if (p.getZ()+5.5 < 5 || serverSteps < 24 || minFoot >= -.15 || maxFoot <= .15)
                    throw new AssertionError("Server did not track stride " + label());
                System.out.println("PRONE PASS movement " + label() + " ticks=" + serverSteps);
                verified = stage;
            }
        }
        if (stage != verified && tick - stageTick > 12) {
            if (stage >= 34) {
                if (!PlayerBody.isProne(p)) throw new AssertionError("Prone motion setup failed");
            } else if (stage >= 14) {
                if (p.getPose() != Pose.STANDING) throw new AssertionError("Standing setup failed");
                if (stage == 14 || (stage == 23 && MOTION_ONLY)) ProneChecks.passenger(p);
                if (stage <= 17) ProneChecks.upright(p, label());
            } else if (stage <= 4) {
                if ((stage >= 3) != PlayerReviveServer.isBleeding(p)) throw new AssertionError("Wrong bleeding state");
                ProneChecks.run(p, label());
            } else if (stage == 5) {
                if (PlayerReviveServer.isBleeding(p) || PlayerBody.isProne(p)) throw new AssertionError("Revival failed");
                System.out.println("PRONE PASS revived");
            } else {
                if (!PlayerBody.isProne(p)) throw new AssertionError("Wrong pose " + label());
                if (stage == 7 || stage == 8 || stage == 10 || stage == 13) {
                    var target = PlayerBody.forHits(p);
                    System.out.println("PRONE SERVER " + label() + " head=" + p.yHeadRot + " torso=" + p.yBodyRot
                            + " zones=" + target.yaw() + " centre=" + target.boxes().getFirst().centre);
                }
                if (stage >= 11) {
                    if ((stage == 11 && Math.abs(p.getZ() - 1.7) > .001)
                            || (stage == 12 && Math.abs(p.getZ() + .7) > .001)
                            || (stage == 13 && Math.abs(p.getYRot() - 90) > .01))
                        throw new AssertionError("Non-vanilla contact " + label() + " " + p.position() + " yaw=" + p.getYRot());
                    System.out.println("PRONE PASS vanilla wall " + label() + " z=" + p.getZ() + " body=" + p.yBodyRot + " view=" + p.getYRot());
                }
            }
            if (!travel()) verified = stage;
        }
    }
}

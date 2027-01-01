package dev.svocraft.test;

import com.atsuishio.superbwarfare.entity.projectile.IAdvancedHitDetection;
import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import com.atsuishio.superbwarfare.init.ModEntities;
import com.tacz.guns.util.EntityUtil;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.entity.shooter.LivingEntityCrawl;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.resources.ResourceLocation;
import com.tacz.guns.util.HitboxHelper;
import io.github.thefakedevs.taczextras.gameplay.body.PlayerBody;
import io.github.thefakedevs.taczextras.gameplay.body.BodyTrace;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.SnowLayerBlock;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;

import static io.github.thefakedevs.taczextras.gameplay.body.PlayerBody.Part.*;

/** Exercises the actual game entry points, not just the cuboid intersection math. */
final class ProneChecks {
    private static EntityKineticBullet firing;
    private static EntityHurtByGunEvent.Pre event;
    static {
        NeoForge.EVENT_BUS.addListener((EntityHurtByGunEvent.Pre e) -> {
            if (firing != null && e.getBullet() == firing) {
                event = e;
                e.setCanceled(true); // Do not change the test player's health or bleeding state.
            }
        });
    }
    private final ServerPlayer p;
    private final Arrow arrow;
    private final EntityKineticBullet kinetic;
    private final ProjectileEntity bullet;
    private final Vec3 pos;
    private int count;

    private ProneChecks(ServerPlayer player) {
        p = player;
        pos = p.position();
        arrow = new Arrow(EntityType.ARROW, p.level());
        kinetic = new EntityKineticBullet(com.tacz.guns.init.ModEntities.BULLET.get(), p.level());
        bullet = new ProjectileEntity(ModEntities.PROJECTILE.get(), p.level());
    }

    private void check(boolean ok, String name) {
        if (!ok) throw new AssertionError("PRONE " + name + " pos=" + p.position() + " yaw=" + p.yBodyRot
                + " pose=" + p.getPose() + " box=" + p.getBoundingBox());
        count++;
    }

    private void close(double actual, double expected, String name) {
        check(Math.abs(actual - expected) < .001, name + " expected=" + expected + " actual=" + actual);
    }

    private void ray(String name, Vec3 from, Vec3 to, PlayerBody.Part expected) {
        boolean hit = expected != null;
        var local = PlayerBody.forHits(p).clip(pos, from, to, 0);
        if ((local == null ? null : local.part()) != expected) {
            var actual = PlayerBody.forHits(p);
            throw new AssertionError(name + " geometry=" + local + " expected=" + expected + " pose=" + p.getPose()
                    + " stance=" + actual.stance() + " yaw=" + actual.yaw() + " boxes="
                    + actual.boxes().stream().map(box -> box.centre).toList());
        }
        count++;
        kinetic.setPos(from);
        kinetic.setDeltaMovement(to.subtract(from));
        var gun = EntityUtil.findEntityOnPath(kinetic, from, to);
        check((gun != null) == hit && (!hit || gun.getEntity() == p && gun.isHeadshot() == (expected == HEAD)),
                name + " TaCZ " + gun);
        var all = EntityUtil.findEntitiesOnPath(kinetic, from, to);
        check(all.stream().filter(r -> r.getEntity() == p).count() == (hit ? 1 : 0), name + " TaCZ piercing");
        if (hit) close(gun.getHitPos().distanceTo(local.location()), 0, name + " TaCZ entry point");
        bullet.setPos(from);
        bullet.setDeltaMovement(to.subtract(from));
        var sbw = bullet.getHitResult(p, from, to);
        check((sbw != null) == hit && (!hit || sbw.getEntity() == p && sbw.isHeadshot() == (expected == HEAD)
                && sbw.isLegShot() == (expected == LEG)), name + " SBW " + sbw);
        arrow.setPos(from);
        arrow.setDeltaMovement(to.subtract(from));
        boolean vanilla = p.getBoundingBox().clip(from, to).isPresent();
        AABB area = new AABB(from, to).inflate(1.0);
        var projectile = ProjectileUtil.getEntityHitResult(p.level(), arrow, from, to, area, e -> e == p, 0);
        check((projectile != null) == vanilla, name + " vanilla arrow");
        var pick = ProjectileUtil.getEntityHitResult(arrow, from, to, area, e -> e == p, 100);
        // The aiming overload accepts a ray starting inside the original hitbox. The
        // projectile overload only clips the segment against its outer faces.
        var aimBox = p.getBoundingBox().inflate(p.getPickRadius());
        boolean vanillaPick = aimBox.contains(from) || aimBox.clip(from, to).isPresent();
        check((pick != null) == vanillaPick, name + " vanilla player pick");
    }

    private Vec3 point(double x, double y, double z) {
        return pos.add(new Vec3(x, y, z).yRot((float) Math.toRadians(-p.yBodyRot)));
    }

    private void vertical(String name, double x, double z, PlayerBody.Part expected) {
        ray(name, point(x, 1.4, z), point(x, -.1, z), expected);
    }

    private void shots(boolean armed) {
        p.setOldPosAndRot();
        for (float yaw : new float[]{0, 45, 90, 135, 180, -135, -90, -45, 17, -179}) {
            p.yBodyRot = p.yHeadRot = yaw;
            vertical("head", 0, .56, HEAD);
            vertical("torso", 0, .02, TORSO);
            vertical("left boot", .14, -.92, LEG);
            vertical("right boot", armed ? .02 : -.16, -.92, LEG);
            vertical("hand", armed ? -.20 : -.32, armed ? 1.14 : .78, ARM);
            vertical("barrel / empty space", 0, 1.48, null);
            vertical("diagonal empty corner", .48, -.72, null);
            ray("side of head", point(-2, .47, .55), point(2, .47, .55), HEAD);
            ray("no box above waist", point(-2, .52, 0), point(2, .52, 0), null);
            ray("short segment", point(-2, .26, .02), point(-.75, .26, .02), null);
            ray("from behind", point(.12, .23, -2), point(.12, .23, 2), LEG);
        }
        p.yBodyRot = p.yHeadRot = 0;
        HitboxHelper.onPlayerTick(p);
        com.atsuishio.superbwarfare.tools.HitboxHelper.INSTANCE.onPlayerTick(p);
        p.yBodyRot = p.yHeadRot = 90;
        for (var box : List.of(HitboxHelper.getFixedBoundingBox(p, p),
                com.atsuishio.superbwarfare.tools.HitboxHelper.getBoundingBox(p, 0))) {
            var stored = BodyTrace.forShot(p, box.expandTowards(0,.0625,0).move(.1,0,.2));
            check(stored != null && stored.yaw() == 0 && stored.armed() == armed, "lag compensation " + box.getClass());
        }
        p.yBodyRot = p.yHeadRot = 0;
    }

    private Vec3 collide(double x, double y, double z) {
        return Entity.collideBoundingBox(p, new Vec3(x, y, z), p.getBoundingBox(), p.level(), List.of());
    }

    // Let SBW select a target, run the hit event and apply its own leg multiplier. Stop at
    // the damage boundary to keep the actor in exactly the same state across test rays.
    private static final class SbwRound extends ProjectileEntity {
        net.minecraft.world.entity.Entity victim;
        float amount;
        boolean head;

        SbwRound(ServerPlayer p) {
            super(ModEntities.PROJECTILE.get(), p.level());
        }

        @Override public void performOnHit(net.minecraft.world.entity.Entity target, float damage,
                                             boolean headshot, double knockback) {
            victim = target;
            amount = damage;
            head = headshot;
        }
    }

    private void fireSbw(String name, double y, double z, boolean wall, PlayerBody.Part expected) {
        var world = p.serverLevel();
        var shooter = EntityType.ZOMBIE.create(world);
        shooter.setPos(pos.add(-3, 0, z));
        var cover = BlockPos.containing(pos.add(-1, y, z));
        if (wall) world.setBlockAndUpdate(cover, Blocks.STONE.defaultBlockState());
        var slow = net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN;
        boolean wasSlow = p.hasEffect(slow);
        try {
            var round = new SbwRound(p);
            round.shooter(shooter).damage(4).velocity(6).headShot(2).legShot(.5f);
            round.setPos(pos.add(-3, y, z));
            round.setDeltaMovement(6, 0, 0);
            round.tick();
            check(expected == null ? round.victim == null :
                    round.victim == p && round.head == (expected == HEAD)
                            && Math.abs(round.amount - (expected == LEG ? 2 : 4)) < .01f,
                    "live SBW " + name + " victim=" + round.victim + " head=" + round.head + " amount=" + round.amount);
        } finally {
            if (wall) world.setBlockAndUpdate(cover, Blocks.AIR.defaultBlockState());
            if (!wasSlow) p.removeEffect(slow);
        }
    }

    private void fire(String name, double y, double z, boolean wall, PlayerBody.Part expected) {
        var world = p.serverLevel();
        var shooter = EntityType.ZOMBIE.create(world);
        shooter.setPos(pos.add(-3, 0, z));
        var id = ResourceLocation.parse("tacz:ak74m");
        var data = TimelessAPI.getCommonGunIndex(id).orElseThrow().getGunData();
        var stack = GunItemBuilder.create().setId(id).setFireMode(data.getFireModeSet().getFirst())
                .setCount(1).setAmmoCount(30).setAmmoInBarrel(true).build(p.registryAccess());
        var operator = IGunOperator.fromLivingEntity(shooter);
        operator.initialData();
        operator.draw(() -> stack);
        var cover = BlockPos.containing(pos.add(-1, y, z));
        if (wall) world.setBlockAndUpdate(cover, Blocks.STONE.defaultBlockState());
        event = null;
        try {
            firing = new EntityKineticBullet(world, shooter, stack, data.getAmmoId(), id, id,
                    false, data, data.getBulletData());
            firing.setPos(pos.add(-3, y, z));
            firing.setDeltaMovement(6, 0, 0);
            firing.tick();
            check(expected == null ? event == null :
                    event != null && event.getHurtEntity() == p && event.isHeadShot() == (expected == HEAD),
                    "live AK-74M " + name + " event=" + event);
        } finally {
            if (wall) world.setBlockAndUpdate(cover, Blocks.AIR.defaultBlockState());
            firing = null;
            event = null;
        }
    }

    private void wallContacts() {
        var world = p.serverLevel();
        BlockPos base = p.blockPosition();
        var stone = Blocks.STONE.defaultBlockState();
        var air = Blocks.AIR.defaultBlockState();
        double edge = p.getBoundingBox().getXsize() * .5;
        var placing = CollisionContext.of(p);
        check(world.isUnobstructed(stone, base.south(), placing), "no placement hook at head");
        check(world.isUnobstructed(stone, base.north(), placing), "no placement hook at boots");
        check(!world.isUnobstructed(stone, base, placing), "vanilla centre is still occupied");
        world.setBlockAndUpdate(base.south(2), stone);
        world.setBlockAndUpdate(base.north(2), stone);
        close(collide(0,0,2).z, 1.5 - edge, "vanilla reach forward");
        close(collide(0,0,-2).z, edge - 1.5, "vanilla reach backward");
        p.move(MoverType.SELF, new Vec3(0,0,2));
        close(p.getZ() - pos.z, 1.5 - edge, "actual vanilla player move");
        p.setPos(pos);
        p.setOnGround(true);
        world.setBlockAndUpdate(base.south(2), air);
        world.setBlockAndUpdate(base.north(2), air);

        // Aiming, inspecting the bullet shapes and turning do not change the player's pose or footprint.
        // PlayerRevive's first server tick can still have an upright vanilla box.
        boolean crouching = p.getPose() == Pose.CROUCHING;
        int roof = p.getPose() == Pose.STANDING ? 2 : 1;
        var ceiling = crouching ? Blocks.STONE_SLAB.defaultBlockState().setValue(
                net.minecraft.world.level.block.SlabBlock.TYPE,
                net.minecraft.world.level.block.state.properties.SlabType.TOP) : stone;
        check(p.getBoundingBox().getYsize() <= (crouching ? 1.5 : roof), "vanilla height fits tunnel");
        for (int i = -2; i <= 2; i++) {
            world.setBlockAndUpdate(base.offset(1,0,i), stone);
            world.setBlockAndUpdate(base.offset(-1,0,i), stone);
            world.setBlockAndUpdate(base.offset(0,roof,i), ceiling);
        }
        for (float yaw : new float[]{0, 45, 90, 135, 180, -135, -90, -45, 0}) {
            p.setYRot(yaw);
            p.yHeadRot = p.yBodyRot = yaw;
            var anchor = p.getBoundingBox();
            var pose = p.getPose();
            var forced = p.getForcedPose();
            var sample = PlayerBody.forHits(p);
            check(sample != null && sample.boxes().size() == 6, "six hit zones in tunnel");
            check(p.getYRot() == yaw && p.yBodyRot == yaw && p.yHeadRot == yaw, "free rotation");
            check(p.getPose() == pose && p.getForcedPose() == forced && p.getBoundingBox() == anchor, "pose is read-only");
            close(collide(0,0,1).z, 1, "1x" + roof + " tunnel");
            close(collide(1,0,0).x, .5 - edge, "same width at every angle");
        }
        for (int i = -2; i <= 2; i++) {
            world.setBlockAndUpdate(base.offset(1,0,i), air);
            world.setBlockAndUpdate(base.offset(-1,0,i), air);
            world.setBlockAndUpdate(base.offset(0,roof,i), air);
        }

        p.setOldPosAndRot();
    }

    private void vanillaMovement() {
        wallContacts();
        // A vanilla arrow or crosshair must not hit a hand outside the default bounding box.
        var from = point(-2, .47, .55);
        var to = point(2, .47, .55);
        arrow.setPos(from);
        arrow.setDeltaMovement(to.subtract(from));
        check(EntityUtil.findEntityOnPath(arrow, from, to) == null, "non-bullet TaCZ query unchanged");
        check(IAdvancedHitDetection.DefaultImpls.getHitResult(bullet, p, from, to) == null, "SBW generic projectiles unchanged");
        var flag = TaczExtrasConfig.PRONE_BODY;
        try {
            flag.set(false);
            check(PlayerBody.forHits(p) == null, "prone disabled");
            kinetic.setPos(from);
            kinetic.setDeltaMovement(to.subtract(from));
            check(EntityUtil.findEntityOnPath(kinetic, from, to) == null, "stock TaCZ prone shot");
            check(bullet.getHitResult(p, from, to) == null, "stock SBW prone shot");
        } finally {
            flag.set(true);
        }
        p.setOldPosAndRot();
    }

    private void crawlControl() {
        var data = new ShooterDataHolder();
        var crawl = new LivingEntityCrawl(p, data);
        var base = p.blockPosition();
        p.setForcedPose(null);
        p.setPose(Pose.STANDING);
        p.setOnGround(true);
        p.setJumping(false);
        for (var obstacle : List.of(base.north(), base.south())) {
            p.serverLevel().setBlockAndUpdate(obstacle, Blocks.STONE.defaultBlockState());
            crawl.crawl(true);
            check(data.isCrawling && p.getForcedPose() == Pose.SWIMMING, "TaCZ can lie beside wall " + obstacle);
            crawl.crawl(false);
            p.serverLevel().setBlockAndUpdate(obstacle, Blocks.AIR.defaultBlockState());
        }
        crawl.crawl(true);
        check(data.isCrawling && p.getForcedPose() == Pose.SWIMMING, "TaCZ starts crawl");
        p.setPose(Pose.SWIMMING);
        crawl.crawl(false);
        check(!data.isCrawling && p.getForcedPose() == null, "TaCZ leaves crawl");
        p.setForcedPose(Pose.SWIMMING);
    }

    static void upright(ServerPlayer p, String name) {
        var test = new ProneChecks(p);
        test.check(p.getPose() == Pose.STANDING && !PlayerBody.isProne(p), "standing setup " + name);
        var shape = PlayerBody.forHits(p);
        test.check(shape != null && shape.standing(), "standing body " + name);
        boolean tacz = shape.stance() == PlayerBody.Stance.PISTOL || shape.stance() == PlayerBody.Stance.RIFLE;
        p.setOldPosAndRot();
        for (float yaw : new float[]{0, 45, 90, 135, 180, -135, -90, -45, 17, -179}) {
            p.yBodyRot = p.yHeadRot = yaw;
            test.ray("head", test.point(0, 1.64, -2), test.point(0, 1.64, 2), HEAD);
            test.ray("torso", test.point(0, .95, -2), test.point(0, .95, 2), TORSO);
            test.ray("leg R", test.point(-.12, .36, -2), test.point(-.12, .36, 2), LEG);
            test.ray("leg L", test.point(.14, .36, -2), test.point(.14, .36, 2), LEG);
            test.ray("outside head", test.point(.28, 1.66, -2), test.point(.28, 1.66, 2), null);
            test.ray("above head", test.point(0, 1.92, -2), test.point(0, 1.92, 2), null);
            test.ray("foot gap", test.point(.275, .26, -2), test.point(.275, .26, 2), null);
            test.ray("short of chest", test.point(.1, .95, -2), test.point(.1, .95, -.65), null);
            if (shape.stance() == PlayerBody.Stance.FREE) {
                test.ray("outside vanilla shoulder", test.point(-.34, 1.13, -2), test.point(-.34, 1.13, 2), ARM);
            } else {
                double z = switch (shape.stance()) {
                    case RIFLE -> .56;
                    case PISTOL -> .35;
                    default -> .41;
                };
                test.ray("outstretched hand", test.point(-2, 1.21, z), test.point(2, 1.21, z), ARM);
            }
        }
        p.yBodyRot = p.yHeadRot = 0;
        test.fire("standing head", 1.63, 0, false, HEAD);
        test.fire("standing leg", .36, tacz ? -.22 : 0, false, LEG);
        test.fire("standing torso", .95, 0, false, TORSO);
        test.fire("standing cover", 1.63, 0, true, null);
        test.fireSbw("standing head", 1.63, 0, false, HEAD);
        test.fireSbw("standing leg", .36, tacz ? -.22 : 0, false, LEG);
        test.fireSbw("standing torso", .95, 0, false, TORSO);
        test.fireSbw("standing cover", 1.63, 0, true, null);
        HitboxHelper.onPlayerTick(p);
        com.atsuishio.superbwarfare.tools.HitboxHelper.INSTANCE.onPlayerTick(p);
        var history = List.of(HitboxHelper.getFixedBoundingBox(p, p),
                com.atsuishio.superbwarfare.tools.HitboxHelper.getBoundingBox(p, 0));
        p.setPose(Pose.SWIMMING);
        for (var box : history) {
            var old = BodyTrace.forShot(p, box);
            test.check(old != null && old.standing() && old.stance() == shape.stance(), "standing history");
        }
        new ProneChecks(p).crouching(name);
        p.setPose(Pose.STANDING);
        var flag = TaczExtrasConfig.STANDING_BODY;
        try {
            flag.set(false);
            var box = p.getBoundingBox();
            test.check(BodyTrace.remember(box, p) == box, "standing disabled");
            test.check(BodyTrace.forShot(p, history.getFirst()) == null, "disabled historical standing shot");
            var from = test.point(.28, 1.66, -2);
            var to = test.point(.28, 1.66, 2);
            test.kinetic.setPos(from);
            test.kinetic.setDeltaMovement(to.subtract(from));
            test.check(EntityUtil.findEntityOnPath(test.kinetic, from, to) != null, "original TaCZ box restored");
            test.check(test.bullet.getHitResult(p, from, to) != null, "original SBW box restored");
            test.check(IAdvancedHitDetection.DefaultImpls.getHitResult(test.bullet, p, from, to) != null,
                    "original SBW advanced box restored");
            p.setPose(Pose.SWIMMING);
            test.check(PlayerBody.forHits(p) != null, "prone still active");
        } finally {
            flag.set(true);
            p.setPose(Pose.STANDING);
        }
        test.wallContacts();
        System.out.println("PRONE PASS " + name + " checks=" + test.count + " TaCZ+SBW");
    }

    private void crouching(String name) {
        p.setPose(Pose.CROUCHING);
        p.setOldPosAndRot();
        var body = PlayerBody.forHits(p);
        check(body != null && body.crouching() && !body.standing() && !PlayerBody.isProne(p),
                name + " crouching");
        close(p.getBoundingBox().getYsize(), 1.5, "original 1.5 clearance");
        close(p.getEyeHeight(), 1.27, "original crouch eye height");
        boolean gun = body.stance() == PlayerBody.Stance.PISTOL || body.stance() == PlayerBody.Stance.RIFLE;
        double headY = gun ? 1.38 : 1.27;
        double legZ = gun ? -.115 : -.235;
        double chestZ = gun ? .03 : -.17;
        for (float yaw : new float[]{0,45,90,135,180,-135,-90,-45,17,-179}) {
            p.yBodyRot = p.yHeadRot = yaw;
            ray("crouch head", point(0,headY,-2),point(0,headY,2),HEAD);
            ray("crouch chest", point(0,.84,-2),point(0,.84,2),TORSO);
            ray("crouch left shin", point(.12,.22,-2),point(.12,.22,2),LEG);
            ray("crouch right shin", point(-.12,.22,-2),point(-.12,.22,2),LEG);
            // A TaCZ head visibly rises above the 1.5-block vanilla box.
            ray("crouch crown",point(0,1.56,-2),point(0,1.56,2),gun ? HEAD : null);
            ray("crouch above head",point(0,1.66,-2),point(0,1.66,2),null);
            ray("crouch beside head",point(.275,headY,-2),point(.275,headY,2),null);
            ray("crouch outside feet",point(.29,.2,-2),point(.29,.2,2),null);
            ray("short of crouch chest",point(0,.84,-2),point(0,.84,-.7),null);
            if (body.stance()==PlayerBody.Stance.FREE) {
                ray("crouch arm",point(-.34,.83,-2),point(-.34,.83,2),ARM);
            } else {
                double y = body.stance()==PlayerBody.Stance.SBW ? .81 : .925;
                ray("crouch raised arm",point(-2,y,.39),point(2,y,.39),ARM);
            }
        }
        p.yBodyRot = p.yHeadRot = 0;
        fire("crouch crown",1.56,.075,false,gun ? HEAD : null);
        fireSbw("crouch crown",1.56,.075,false,gun ? HEAD : null);
        fire("crouch head",headY,0,false,HEAD);
        fire("crouch torso",.84,chestZ,false,TORSO);
        fire("crouch leg",.27,legZ,false,LEG);
        fire("crouch cover",headY,0,true,null);
        fireSbw("crouch head",headY,0,false,HEAD);
        fireSbw("crouch torso",.84,chestZ,false,TORSO);
        fireSbw("crouch leg",.27,legZ,false,LEG);
        fireSbw("crouch cover",headY,0,true,null);
        if (p instanceof net.neoforged.neoforge.common.util.FakePlayer) checkArmWidths();
        var vanilla = p.getBoundingBox();
        HitboxHelper.onPlayerTick(p);
        com.atsuishio.superbwarfare.tools.HitboxHelper.INSTANCE.onPlayerTick(p);
        var samples = List.of(HitboxHelper.getFixedBoundingBox(p,p),
                com.atsuishio.superbwarfare.tools.HitboxHelper.getBoundingBox(p,0));
        p.setPose(Pose.STANDING);
        check(BodyTrace.forShot(p, vanilla) == null, "never apply standing to old crouch height");
        for (var box : samples) {
            var old = BodyTrace.forShot(p,box.expandTowards(0,.0625,0).move(.12,0,-.2));
            check(old != null && old.crouching() && old.stance()==body.stance(), "crouch history");
        }
        var upright = p.getBoundingBox();
        p.setPose(Pose.CROUCHING);
        check(BodyTrace.forShot(p,upright)==null,"never apply crouch to old standing height");
        var flag = TaczExtrasConfig.CROUCHING_BODY;
        try {
            flag.set(false);
            check(PlayerBody.forHits(p)==null && BodyTrace.remember(vanilla,p)==vanilla, "crouch switch");
            check(BodyTrace.forShot(p,samples.getFirst())==null, "disabled historical crouch");
            var from=point(.28,1.35,-2);
            var to=point(.28,1.35,2);
            kinetic.setPos(from);
            kinetic.setDeltaMovement(to.subtract(from));
            check(EntityUtil.findEntityOnPath(kinetic,from,to)!=null, "stock TaCZ crouch restored");
            check(bullet.getHitResult(p,from,to)!=null, "stock SBW crouch restored");
            p.setPose(Pose.STANDING);
            check(PlayerBody.forHits(p).standing(), "standing remains active");
            p.setPose(Pose.SWIMMING);
            check(PlayerBody.isProne(p), "prone remains active");
        } finally {
            flag.set(true);
            p.setPose(Pose.CROUCHING);
        }
        wallContacts();
        p.setPose(Pose.STANDING);
        System.out.println("PRONE PASS " + name.replace("standing","crouching") + " checks=" + count + " TaCZ+SBW");
    }

    private void checkArmWidths() {
        var properties = p.getGameProfile().getProperties();
        var old = List.copyOf(properties.get("textures"));
        try {
            for (int pixels : new int[]{3,4,3}) {
                String skin = pixels == 3 ? "{\"metadata\":{\"model\":\"slim\"}}" : "{}";
                String data = "{\"textures\":{\"SKIN\":" + skin + "}}";
                var raw = java.util.Base64.getEncoder().encodeToString(data.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                properties.removeAll("textures");
                properties.put("textures", new com.mojang.authlib.properties.Property("textures",raw));
                var boxes = PlayerBody.forHits(p).boxes();
                for (int i=2;i<=3;i++) close(boxes.get(i).bounds.getXsize(),pixels*.9375/16,"arm width");
            }
            properties.removeAll("textures");
            properties.put("textures",new com.mojang.authlib.properties.Property("textures","!"));
            int standard = Math.floorMod(p.getUUID().hashCode(),18)<9 ? 3 : 4;
            close(PlayerBody.forHits(p).boxes().get(2).bounds.getXsize(),standard*.9375/16,"invalid profile fallback");
        } finally {
            properties.removeAll("textures");
            properties.putAll("textures",old);
        }
    }

    static void compatibility(ServerPlayer p) {
        var test = new ProneChecks(p);
        var world = p.serverLevel();
        var other = EntityType.ZOMBIE.create(world);
        other.setPos(p.position().add(0, 0, -3));
        var old = other.getBoundingBox();
        test.check(BodyTrace.forShot(other, old) == null, "mob unchanged");
        var from = test.point(0, 1.65, -2);
        var to = test.point(0, 1.65, 2);
        test.kinetic.setOwner(other);
        test.kinetic.setPos(from);
        test.kinetic.setDeltaMovement(to.subtract(from));
        var board = world.getScoreboard();
        if (p.getTeam() != null || board.getPlayerTeam("probe_body") != null)
            throw new AssertionError("Expected disposable dedicated world without teams");
        var team = board.addPlayerTeam("probe_body");
        var policy = com.tacz.guns.config.common.AmmoConfig.IGNORE_TEAM_FRIENDLY_FIRE;
        var original = policy.get();
        try {
            board.addPlayerToTeam(p.getScoreboardName(), team);
            board.addPlayerToTeam(other.getScoreboardName(), team);
            policy.set(true);
            team.setAllowFriendlyFire(false);
            test.check(EntityUtil.findEntityOnPath(test.kinetic, from, to) == null, "friendly-fire protection");
            team.setAllowFriendlyFire(true);
            test.check(EntityUtil.findEntityOnPath(test.kinetic, from, to) != null, "friendly-fire allowed");
        } finally {
            policy.set(original);
            board.removePlayerTeam(team);
        }
        var special = new ProjectileEntity(ModEntities.PROJECTILE.get(), world).beast();
        // Beast adds three blocks in every direction. Start outside even the expanded bounds.
        var wideStart = test.point(2, 1.66, -6);
        var wideEnd = test.point(2, 1.66, 6);
        test.check(test.bullet.getHitResult(p, wideStart, wideEnd) == null, "normal SBW projectile stays precise");
        test.check(special.getHitResult(p, wideStart, wideEnd) != null,
                "SBW Beast keeps its own expanded collision");
        System.out.println("PRONE PASS compatibility checks=" + test.count + " teams, mobs, SBW Beast");
    }

    // NeoForge FakePlayer.startRiding always returns false. Use the actual demo connection.
    static void passenger(ServerPlayer p) {
        var test = new ProneChecks(p);
        var world = p.serverLevel();
        var seat = EntityType.BOAT.create(world);
        seat.setPos(p.position());
        world.addFreshEntity(seat);
        try {
            test.check(p.startRiding(seat, true), "boarding for compatibility check");
            test.check(PlayerBody.forHits(p) == null, "riding unchanged");
            p.setPose(Pose.SWIMMING);
            test.check(PlayerBody.forHits(p) == null && PlayerBody.prone(p) == null, "riding overrides prone");
        } finally {
            p.stopRiding();
            seat.discard();
            p.setPose(Pose.STANDING);
            p.connection.teleport(test.pos.x, test.pos.y, test.pos.z, 0, 0);
        }
        System.out.println("PRONE PASS passenger checks=" + test.count);
    }

    static void run(ServerPlayer p, String name) {
        ProneChecks test = new ProneChecks(p);
        boolean armed = name.endsWith("armed");
        test.check(PlayerBody.isProne(p), "active " + name);
        test.check(PlayerBody.prone(p).armed() == armed, "weapon " + name);
        test.shots(armed);
        test.fire("head", .47, .55, false, HEAD);
        test.fire("feet", armed ? .09 : .20, -.86, false, LEG);
        test.fire("centre", .21, .01, false, TORSO);
        test.fire("above", .52, .01, false, null);
        test.fire("cover", .47, .55, true, null);
        test.fireSbw("head", .47, .55, false, HEAD);
        test.fireSbw("feet", armed ? .09 : .20, -.86, false, LEG);
        test.fireSbw("centre", .21, .01, false, TORSO);
        test.fireSbw("above", .52, .01, false, null);
        test.fireSbw("cover", .47, .55, true, null);
        test.vanillaMovement();
        if (!name.startsWith("wounded")) test.crawlControl();
        System.out.println("PRONE PASS " + name + " checks=" + test.count);
    }
}

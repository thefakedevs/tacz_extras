package dev.svocraft.test;

import com.atsuishio.superbwarfare.entity.projectile.ProjectileEntity;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.init.ModEntities;
import com.atsuishio.superbwarfare.tools.OBB;
import com.mojang.authlib.GameProfile;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.config.common.AmmoConfig;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.EntityUtil;
import com.tacz.guns.util.HitboxHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class PickupPassengerChecks {
    private static final Vec3 FIELD = new Vec3(0, 80, 0);
    private static final float HEALTH = 100;
    private static final List<Entity> targets = new ArrayList<>();
    private static EntityKineticBullet firing;
    private static int checks;
    private static int bulletSpawns;

    private record Ray(Vec3 start, Vec3 end, Vec3 rider, Vec3 broad) {}

    private static final class LocalListener extends ServerGamePacketListenerImpl {
        LocalListener(MinecraftServer server, ServerPlayer player) {
            super(server, new Connection(PacketFlow.SERVERBOUND), player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        @Override public void send(Packet<?> packet) {}
        @Override public void send(Packet<?> packet, PacketSendListener listener) {}
    }

    private static void check(boolean ok, String context) {
        if (!ok) throw new AssertionError("PICKUP " + context);
        checks++;
    }

    private static ServerPlayer player(MinecraftServer server, String name) {
        var level = server.overworld();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        player.connection = new LocalListener(server, player);
        player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
        player.setHealth(HEALTH);
        player.setNoGravity(true);
        player.setPos(FIELD.add(0, 0, 24));
        level.addNewPlayer(player);
        // The entire probe runs synchronously from ServerStartedEvent, before the normal 60-tick spawn immunity expires.
        try {
            var spawnProtection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            spawnProtection.setAccessible(true);
            spawnProtection.setInt(player, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot clear fixture spawn immunity", e);
        }
        return player;
    }

    private static void reset(ServerPlayer player) {
        player.setHealth(HEALTH);
        player.invulnerableTime = player.hurtTime = 0;
        player.removeAllEffects();
        player.setDeltaMovement(Vec3.ZERO);
    }

    private static void stationaryHistory(ServerPlayer rider) {
        HitboxHelper.onPlayerLoggedOut(rider);
        HitboxHelper.onPlayerTick(rider);
        HitboxHelper.onPlayerTick(rider);
    }

    private static void mount(VehicleEntity vehicle, ServerPlayer rider, int seat) {
        rider.stopRiding();
        vehicle.setEntityIndexOverride(entity -> seat);
        check(rider.startRiding(vehicle, true), "mount seat " + seat);
        check(vehicle.getSeatIndex(rider) == seat, "seat index " + seat + " actual=" + vehicle.getSeatIndex(rider));
        vehicle.positionRider(rider, Entity::setPos);
        rider.setOldPosAndRot();
        stationaryHistory(rider);
        reset(rider);
    }

    private static void position(VehicleEntity vehicle, ServerPlayer rider, Vec3 pos, float yaw) {
        vehicle.setPos(pos);
        vehicle.setYRot(yaw);
        vehicle.setOldPosAndRot();
        vehicle.updateOBB();
        vehicle.refreshBoundingBoxFromOBBs();
        if (rider.getVehicle() == vehicle) {
            vehicle.positionRider(rider, Entity::setPos);
            rider.setOldPosAndRot();
            stationaryHistory(rider);
        }
    }

    private static double firstPart(VehicleEntity vehicle, Vec3 from, Vec3 to) {
        double nearest = Double.POSITIVE_INFINITY;
        for (OBB part : vehicle.getOBBs()) {
            if (part.part == OBB.Part.COLLISION) continue;
            if (part.contains(from)) return 0;
            var hit = part.clip(OBB.vec3ToVector3d(from), OBB.vec3ToVector3d(to));
            if (hit.isPresent()) nearest = Math.min(nearest, from.distanceToSqr(OBB.vector3dToVec3(hit.get())));
        }
        return nearest;
    }

    private static Ray ray(VehicleEntity vehicle, ServerPlayer rider, Entity owner, Vec3 direction, boolean covered) {
        AABB playerBox = HitboxHelper.getFixedBoundingBox(rider, owner);
        AABB broadBox = HitboxHelper.getFixedBoundingBox(vehicle, owner);
        Vec3 center = playerBox.getCenter();
        for (double y = playerBox.maxY - .15; y > playerBox.minY + .15; y -= .1) {
            Vec3 point = new Vec3(center.x, y, center.z);
            Vec3 from = point.add(direction.scale(8));
            Vec3 to = point.add(direction.scale(-8));
            var riderHit = playerBox.clip(from, to);
            var broadHit = broadBox.clip(from, to);
            if (riderHit.isEmpty() || broadHit.isEmpty()) continue;
            double riderDistance = from.distanceToSqr(riderHit.get());
            if (from.distanceToSqr(broadHit.get()) > riderDistance) continue;
            if ((firstPart(vehicle, from, to) <= riderDistance) == covered)
                return new Ray(from, to, riderHit.get(), broadHit.get());
        }
        return null;
    }

    private static EntityKineticBullet round(ServerPlayer shooter, Vec3 from, Vec3 to) {
        var id = ResourceLocation.parse("tacz:ak74m");
        var data = TimelessAPI.getCommonGunIndex(id).orElseThrow().getGunData();
        var stack = GunItemBuilder.create().setId(id).setFireMode(data.getFireModeSet().getFirst())
                .setCount(1).setAmmoCount(30).setAmmoInBarrel(true).build(shooter.registryAccess());
        var operator = IGunOperator.fromLivingEntity(shooter);
        operator.initialData();
        operator.draw(() -> stack);
        var bullet = new EntityKineticBullet(shooter.level(), shooter, stack, data.getAmmoId(), id, id,
                false, data, data.getBulletData());
        bullet.setPos(from);
        bullet.setDeltaMovement(to.subtract(from));
        return bullet;
    }

    private static void fire(ServerPlayer shooter, ServerPlayer rider, VehicleEntity vehicle, Ray ray,
                             boolean covered, String name) {
        reset(rider);
        vehicle.setHealth(vehicle.getMaxHealth());
        shooter.setPos(ray.start.add(0, -1.6, 0));
        shooter.setOldPosAndRot();
        targets.clear();
        firing = round(shooter, ray.start, ray.end);
        try {
            var selected = EntityUtil.findEntityOnPath(firing, ray.start, ray.end);
            check(selected != null && selected.getEntity() == (covered ? vehicle : rider),
                    name + " selected=" + (selected == null ? null : selected.getEntity()) + " ray=" + ray);
            firing.tick();
            check(covered ? rider.getHealth() == HEALTH : rider.getHealth() < HEALTH,
                    name + " actual health=" + rider.getHealth() + " targets=" + targets);
            check(targets.stream().filter(entity -> entity == rider).count() == (covered ? 0 : 1),
                    name + " TaCZ event count " + targets);
            System.out.println("PICKUP HIT " + name + " health=" + rider.getHealth() + " events=" + targets.size());
        } finally {
            firing.discard();
            firing = null;
        }
    }

    private static void sbw(ServerPlayer shooter, ServerPlayer rider, VehicleEntity vehicle, Ray ray,
                            boolean covered, String name) {
        reset(rider);
        vehicle.setHealth(vehicle.getMaxHealth());
        shooter.setPos(ray.start.add(0, -1.6, 0));
        shooter.setOldPosAndRot();
        var bullet = new ProjectileEntity(ModEntities.PROJECTILE.get(), rider.level());
        bullet.shooter(shooter).damage(12).velocity(16).headShot(1).legShot(1);
        bullet.setPos(ray.start);
        bullet.setDeltaMovement(ray.end.subtract(ray.start));
        bullet.tick();
        check(covered ? rider.getHealth() == HEALTH : rider.getHealth() < HEALTH,
                "SBW " + name + " actual health=" + rider.getHealth());
        System.out.println("PICKUP SBW " + name + " health=" + rider.getHealth());
        bullet.discard();
    }

    private static void segmented(ServerPlayer shooter, ServerPlayer rider, VehicleEntity vehicle, Ray ray) {
        reset(rider);
        vehicle.setHealth(vehicle.getMaxHealth());
        shooter.setPos(ray.start.add(0, -1.6, 0));
        shooter.setOldPosAndRot();
        Vec3 split = ray.broad.lerp(ray.rider, .5);
        check(split.distanceToSqr(ray.broad) > 1e-5, "segment fixture has a genuine gap");
        targets.clear();
        firing = round(shooter, ray.start, split);
        try {
            firing.tick();
            check(!firing.isRemoved() && rider.getHealth() == HEALTH && targets.isEmpty(),
                    "early segment crossed only empty vehicle AABB, health=" + rider.getHealth() + " targets=" + targets);
            firing.setPos(split);
            firing.setDeltaMovement(ray.end.subtract(split));
            firing.tick();
            check(rider.getHealth() < HEALTH && targets.stream().filter(entity -> entity == rider).count() == 1,
                    "next segment must hit rider once, health=" + rider.getHealth() + " targets=" + targets);
            System.out.println("PICKUP SEGMENTED health=" + rider.getHealth() + " events=" + targets.size());
        } finally {
            firing.discard();
            firing = null;
        }
    }

    private static Ray findRay(VehicleEntity vehicle, ServerPlayer rider, Entity owner, boolean covered) {
        for (int angle = 0; angle < 360; angle += 15) {
            double radians = Math.toRadians(angle);
            Ray candidate = ray(vehicle, rider, owner, new Vec3(Math.cos(radians), 0, Math.sin(radians)), covered);
            if (candidate != null) return candidate;
        }
        throw new AssertionError("PICKUP missing " + (covered ? "covered" : "exposed") + " fixture for seat "
                + vehicle.getSeatIndex(rider) + " yaw=" + vehicle.getYRot() + " player=" + rider.getBoundingBox());
    }

    private static void insideAndPiercing(ServerPlayer shooter, ServerPlayer rider, VehicleEntity vehicle, Ray ray) {
        Vec3 dir = ray.end.subtract(ray.start).normalize();
        double depth = Math.sqrt(firstPart(vehicle, ray.start, ray.end));
        Vec3 part = ray.start.add(dir.scale(depth));
        Vec3 insideBroad = ray.broad.lerp(part, .5);
        check(insideBroad.distanceToSqr(ray.broad) > 1e-5 && Double.isFinite(depth), "inside AABB fixture");
        check(firstPart(vehicle, insideBroad, ray.end) > 0, "start in empty AABB before panel");
        fire(shooter, rider, vehicle, new Ray(insideBroad, ray.end, ray.rider, insideBroad), true, "inside broad before panel");

        reset(rider);
        vehicle.setHealth(vehicle.getMaxHealth());
        targets.clear();
        shooter.setPos(ray.start.add(0, -1.6, 0));
        shooter.setOldPosAndRot();
        Vec3 insidePanel = part.add(dir.scale(.02));
        firing = round(shooter, ray.start, insidePanel);
        try {
            var pierce = EntityKineticBullet.class.getDeclaredField("pierce");
            pierce.setAccessible(true);
            pierce.setInt(firing, 3);
            firing.tick();
            check(!firing.isRemoved() && targets.stream().filter(entity -> entity == vehicle).count() == 1,
                    "first piercing segment must hit hull once " + targets);
            firing.setPos(insidePanel);
            firing.setDeltaMovement(ray.end.subtract(insidePanel));
            firing.tick();
            check(targets.stream().filter(entity -> entity == vehicle).count() == 1,
                    "second piercing segment must not hit same hull again " + targets);
            check(rider.getHealth() < HEALTH && targets.stream().filter(entity -> entity == rider).count() == 1,
                    "piercing round continues to rider once " + targets + " health=" + rider.getHealth());
            System.out.println("PICKUP PIERCING targets=" + targets + " riderHealth=" + rider.getHealth());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot set test penetration count", e);
        } finally {
            firing.discard();
            firing = null;
        }
    }

    private static void friendly(ServerPlayer shooter, ServerPlayer rider, Ray ray) {
        var scoreboard = rider.getScoreboard();
        var team = scoreboard.addPlayerTeam("pickup_friend");
        scoreboard.addPlayerToTeam(shooter.getScoreboardName(), team);
        scoreboard.addPlayerToTeam(rider.getScoreboardName(), team);
        team.setAllowFriendlyFire(false);
        boolean old = AmmoConfig.IGNORE_TEAM_FRIENDLY_FIRE.get();
        try {
            for (boolean bypass : new boolean[]{true, false}) {
                AmmoConfig.IGNORE_TEAM_FRIENDLY_FIRE.set(bypass);
                reset(rider);
                shooter.setPos(ray.start.add(0, -1.6, 0));
                shooter.setOldPosAndRot();
                targets.clear();
                firing = round(shooter, ray.start, ray.end);
                firing.tick();
                check(rider.getHealth() == HEALTH, "friendly fire disabled setting=" + bypass + " health=" + rider.getHealth());
                firing.discard();
                firing = null;
            }
            team.setAllowFriendlyFire(true);
            reset(rider);
            targets.clear();
            firing = round(shooter, ray.start, ray.end);
            firing.tick();
            check(rider.getHealth() < HEALTH, "friendly fire enabled should permit damage");
        } finally {
            if (firing != null) firing.discard();
            firing = null;
            AmmoConfig.IGNORE_TEAM_FRIENDLY_FIRE.set(old);
            scoreboard.removePlayerTeam(team);
        }
        System.out.println("PICKUP FRIENDLY PASS");
    }

    private static void variant(ServerLevel level, ServerPlayer shooter, ServerPlayer rider, EntityType<? extends VehicleEntity> type) {
        var vehicle = type.create(level);
        vehicle.setNoGravity(true);
        position(vehicle, rider, FIELD, 0);
        level.addFreshEntity(vehicle);
        mount(vehicle, rider, 2);
        check(!vehicle.isEnclosed(rider), "variant gunner must be exposed " + type);
        Ray open = findRay(vehicle, rider, shooter, false);
        fire(shooter, rider, vehicle, open, false, "gunner " + type);
        sbw(shooter, rider, vehicle, open, false, "gunner " + type);
        rider.stopRiding();
        vehicle.discard();
    }

    private static void stockVehicle(ServerLevel level, ServerPlayer shooter, ServerPlayer rider,
                                     EntityType<? extends VehicleEntity> type, int seat) {
        var vehicle = type.create(level);
        vehicle.setNoGravity(true);
        position(vehicle, rider, FIELD, 0);
        level.addFreshEntity(vehicle);
        mount(vehicle, rider, seat);
        AABB broad = HitboxHelper.getFixedBoundingBox(vehicle, shooter);
        AABB playerBox = HitboxHelper.getFixedBoundingBox(rider, shooter);
        Vec3 start = null, end = null, expected = null;
        for (double z = broad.minZ + .1; z < broad.maxZ; z += .2) {
            Vec3 from = new Vec3(broad.minX - 4, broad.minY + .15, z);
            Vec3 to = new Vec3(broad.maxX + 4, from.y, z);
            var hit = broad.clip(from, to);
            if (hit.isPresent() && playerBox.clip(from, to).isEmpty()) {
                start = from;
                end = to;
                expected = hit.get();
                break;
            }
        }
        check(expected != null, "stock vehicle fixture " + type);
        shooter.setPos(start.add(0, -1.6, 0));
        shooter.setOldPosAndRot();
        var bullet = round(shooter, start, end);
        try {
            var selected = EntityUtil.findEntityOnPath(bullet, start, end);
            check(selected != null && selected.getEntity() == vehicle && selected.getHitPos().distanceTo(expected) < 1e-6,
                    "stock vehicle AABB unchanged " + type + " selected=" + selected);
        } finally {
            bullet.discard();
            rider.stopRiding();
            vehicle.discard();
        }
    }

    static void run(MinecraftServer server) {
        if (!server.isPvpAllowed() || server.getPlayerCount() != 0) throw new IllegalStateException("empty local PvP fixture required");
        ServerLevel level = server.overworld();
        level.getChunkAt(BlockPos.containing(FIELD));
        var shooter = player(server, "PickupShooter");
        var rider = player(server, "PickupRider");
        var pickup = ModEntities.SODAYO_PICK_UP.get().create(level);
        pickup.setNoGravity(true);
        position(pickup, rider, FIELD, 0);
        level.addFreshEntity(pickup);
        NeoForge.EVENT_BUS.addListener((EntityHurtByGunEvent.Pre event) -> {
            if (event.getBullet() == firing) targets.add(event.getHurtEntity());
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) -> {
            if (event.getEntity() instanceof EntityKineticBullet || event.getEntity() instanceof ProjectileEntity) bulletSpawns++;
        });
        var directions = List.of(new Vec3(1, 0, 0), new Vec3(-1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 0, -1));
        Ray segmentedRay = null;
        for (int seat = 2; seat < 8; seat++) {
            mount(pickup, rider, seat);
            check(!pickup.isEnclosed(rider), "seat open " + seat);
            Ray open = null;
            for (Vec3 direction : directions) {
                Ray candidate = ray(pickup, rider, shooter, direction, false);
                if (candidate == null) continue;
                if (open == null) open = candidate;
                if (seat == 2 && candidate.broad.distanceToSqr(candidate.rider) > .01) segmentedRay = candidate;
                fire(shooter, rider, pickup, candidate, false, "seat " + seat + " direction " + direction);
            }
            check(open != null, "fixture open ray seat " + seat + " player=" + rider.getBoundingBox() + " vehicle=" + pickup.getBoundingBox());
            sbw(shooter, rider, pickup, open, false, "seat " + seat);
        }
        mount(pickup, rider, 2);
        check(segmentedRay != null, "segmented fixture");
        segmented(shooter, rider, pickup, segmentedRay);
        Ray covered = findRay(pickup, rider, shooter, true);
        fire(shooter, rider, pickup, covered, true, "solid cover");
        sbw(shooter, rider, pickup, covered, true, "solid cover");
        insideAndPiercing(shooter, rider, pickup, covered);
        friendly(shooter, rider, segmentedRay);

        for (float yaw : new float[]{45, 130}) {
            position(pickup, rider, FIELD, yaw);
            var open = findRay(pickup, rider, shooter, false);
            fire(shooter, rider, pickup, open, false, "turned pickup " + yaw);
            fire(shooter, rider, pickup, findRay(pickup, rider, shooter, true), true, "turned cover " + yaw);
        }
        position(pickup, rider, FIELD, 0);
        HitboxHelper.onPlayerTick(rider);
        pickup.setPos(FIELD.add(.6, 0, .3));
        pickup.setYRot(20);
        pickup.updateOBB();
        pickup.refreshBoundingBoxFromOBBs();
        pickup.positionRider(rider, Entity::setPos);
        HitboxHelper.onPlayerTick(rider);
        fire(shooter, rider, pickup, findRay(pickup, rider, shooter, false), false, "moving and turning pickup");
        fire(shooter, rider, pickup, findRay(pickup, rider, shooter, true), true, "moving and turning cover");

        position(pickup, rider, FIELD, 0);
        for (int seat = 0; seat < 2; seat++) {
            mount(pickup, rider, seat);
            check(pickup.isEnclosed(rider), "closed seat " + seat);
            fire(shooter, rider, pickup, findRay(pickup, rider, shooter, true), true, "closed seat " + seat);
        }
        rider.stopRiding();
        pickup.discard();
        variant(level, shooter, rider, ModEntities.SODAYO_PICK_UP_HMG.get());
        variant(level, shooter, rider, ModEntities.SODAYO_PICK_UP_TOW.get());
        stockVehicle(level, shooter, rider, ModEntities.TRUCK.get(), 1);
        stockVehicle(level, shooter, rider, ModEntities.AH_6.get(), 2);
        stockVehicle(level, shooter, rider, ModEntities.SODAYO_PICK_UP_ROCKET.get(), 1);
        check(bulletSpawns == 0, "no new projectile from any trace, count=" + bulletSpawns);
        System.out.println("PICKUP DEDICATED DONE checks=" + checks);
    }
}

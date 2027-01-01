package dev.svocraft.test;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.init.ModKeyMappings;
import com.mojang.blaze3d.platform.InputConstants;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import io.github.thefakedevs.taczextras.client.UnderbarrelClient;
import io.github.thefakedevs.taczextras.client.UnderbarrelSight;
import io.github.thefakedevs.taczextras.client.UnderbarrelView;
import io.github.thefakedevs.taczextras.gameplay.Underbarrel;
import io.github.thefakedevs.taczextras.network.UnderbarrelAction;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static dev.svocraft.test.UnderbarrelTest.*;

/** Integrated world only. Exercise a real player, SBW seat changes and client/server inputs. */
final class UnderbarrelVehicleTest {
    private static final String[] VEHICLES = {"aerosani:atv_4x4", "superbwarfare:t_90a", "superbwarfare:lav_150"};
    private static final int MOUSE = GLFW.GLFW_MOUSE_BUTTON_LEFT;
    private static final String SHOT = "key.tacz_extras.underbarrel";
    private int index;
    private int step;
    private int wait;
    private int initialReserve;
    private int conflicts;
    private int initialRifleRounds;
    private int magazine;
    private double parkedAtZ;
    private CompletableFuture<Void> task = CompletableFuture.completedFuture(null);

    private void next(int ticks) {
        step++;
        wait = ticks;
    }

    private static int rifleRounds(Minecraft client) {
        var player = client.player;
        var gunStack = player.getMainHandItem();
        var gun = IGun.getIGunOrNull(gunStack);
        int rounds = gun.getCurrentAmmoCount(gunStack) + (gun.hasBulletInBarrel(gunStack) ? 1 : 0);
        for (var item : player.getInventory().items) {
            var ammo = IAmmo.getIAmmoOrNull(item);
            if (ammo != null && ammo.isAmmoOfGun(gunStack, item)) rounds += item.getCount();
        }
        return rounds;
    }

    private void issue(boolean good, String detail) {
        if (good) return;
        conflicts++;
        System.out.println("UB_CONFLICT " + VEHICLES[index] + " step=" + step + " " + detail);
    }

    private static void mouseBinding(Minecraft mc) {
        KeyMapping shot = null;
        for (KeyMapping binding : mc.options.keyMappings) {
            System.out.printf("UB_BIND %s %s %s%n", binding.getName(), binding.getKey().getName(), binding.getKeyModifier());
            if (binding.getName().equals(SHOT)) shot = binding;
        }
        check(shot != null, "registered underbarrel binding");
        check(shot.getDefaultKeyModifier() == KeyModifier.ALT && shot.getDefaultKey().equals(InputConstants.Type.MOUSE.getOrCreate(MOUSE)),
                "Alt + left click is the built-in default");
        check(shot.getKeyModifier() == KeyModifier.ALT && shot.getKey().equals(InputConstants.Type.MOUSE.getOrCreate(MOUSE)),
                "test profile loaded Alt + left click");
    }

    private static boolean launcherInterceptsVehicleClick() {
        int modifiers = GLFW.GLFW_MOD_ALT;
        var down = new InputEvent.MouseButton.Pre(MOUSE, GLFW.GLFW_PRESS, modifiers);
        // SBW can cancel the left mouse button itself while operating a weapon.
        UnderbarrelClient.onMouse(down);
        var up = new InputEvent.MouseButton.Pre(MOUSE, GLFW.GLFW_RELEASE, modifiers);
        UnderbarrelClient.onMouse(up);
        check(!up.isCanceled(), "mouse release");
        return down.isCanceled();
    }

    private void server(Minecraft mc, Consumer<ServerPlayer> operation) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        task = CompletableFuture.runAsync(() -> operation.accept(server.getPlayerList().getPlayer(id)), server);
    }

    private void board(Minecraft client) {
        String id = VEHICLES[index];
        server(client, p -> {
            var level = p.serverLevel();
            var vehicle = (VehicleEntity) BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(id)).create(level);
            check(vehicle != null && vehicle.getMaxPassengers() >= 2, "multiple seats " + id);
            vehicle.moveTo(p.getX(), p.getY() + .2, p.getZ(), 0, 0);
            check(level.addFreshEntity(vehicle), "spawn " + id);
            parkedAtZ = vehicle.getZ();
            vehicle.setEnergy(vehicle.getMaxEnergy());
            check(p.startRiding(vehicle, true) && vehicle.getSeatIndex(p) == 0, "driver " + id);
            check(!Underbarrel.canOperate(p), "server blocks driver input");
        });
    }

    private void switchSeat(Minecraft client, boolean drove) {
        server(client, p -> {
            var vehicle = (VehicleEntity) p.getVehicle();
            if (drove) check(Math.abs(vehicle.getZ() - parkedAtZ) > .1, "SBW throttle moves the vehicle");
            System.out.printf("UB_DRIVE %s at=%s energy=%s%n", vehicle.getType(), vehicle.position(), vehicle.getEnergy());
            check(vehicle.changeSeat(p, 1) && vehicle.getSeatIndex(p) == 1, "SBW seat switch");
            check(!Underbarrel.canOperate(p), "server blocks passenger input");
        });
    }

    private void leave(Minecraft client) {
        server(client, p -> {
            var vehicle = (VehicleEntity) p.getVehicle();
            p.stopRiding();
            vehicle.discard();
            p.connection.teleport(.5, -59, .5, 180, -15);
        });
    }

    private void inSeat(Minecraft mc, int seat, boolean loaded) {
        var player = mc.player;
        check(player.getVehicle() instanceof VehicleEntity vehicle && vehicle.getSeatIndex(player) == seat,
                "client seat " + seat + " at " + step);
        check(!Underbarrel.canOperate(player), "client blocks mounted actions");
        boolean blocked = !VEHICLES[index].equals("aerosani:atv_4x4") || seat == 0;
        check(UnderbarrelClient.vehicleBlocksRifle() == blocked, "SBW hand policy at seat " + seat);
        issue(!UnderbarrelSight.selected() && UnderbarrelSight.blend() == 0, "launcher sight stayed active");
        issue(UnderbarrelSight.modelFov(75) == 75 && UnderbarrelSight.sensitivityFov(60, 75) == 60,
                "camera or sensitivity affected");
        issue(UnderbarrelView.aimWeight(1) == 1, "mounted reload animation");
        for (int mods : new int[]{0, GLFW.GLFW_MOD_SHIFT}) {
            var key = new InputEvent.Key(GLFW.GLFW_KEY_R, 0, GLFW.GLFW_PRESS, mods);
            issue(!UnderbarrelClient.takesReloadKey(key), mods == 0 ? "R intercepted" : "Shift+R intercepted");
            key(GLFW.GLFW_KEY_R, mods);
        }
        issue(!launcherInterceptsVehicleClick(), "Alt + left click consumed by the launcher in a vehicle");
        issue(!UnderbarrelSight.consumeSwitch(), "sight switch claimed");
        // Even a direct packet bypassing all client-side checks must be harmless.
        PacketDistributor.sendToServer(new UnderbarrelAction(!loaded, player.getInventory().selected));
        System.out.println("UB_SEAT " + VEHICLES[index] + " seat=" + seat + " loaded=" + loaded);
    }

    boolean tick(Minecraft client, boolean loaded, int reserve, int shots, int sounds, Consumer<String> screenshot) {
        if (!task.isDone()) return false;
        task.join();
        if (--wait > 0) return false;
        var player = client.player;
        var stack = player.getMainHandItem();
        int rounds = IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack);
        String id = VEHICLES[index].split(":")[1];
        switch (step) {
            case 0 -> {
                if (index == 0) mouseBinding(client);
                initialReserve = reserve;
                initialRifleRounds = rifleRounds(client);
                magazine = rounds;
                check(!loaded && initialReserve > 0, "empty before boarding");
                key(GLFW.GLFW_KEY_R, 0);
                next(13);
            }
            case 1 -> {
                check(!loaded && UnderbarrelView.aimWeight(1) < .1, "started loading on foot");
                board(client);
                next(60);
            }
            case 2 -> {
                check(!loaded && reserve == initialReserve, "boarding cancels reload");
                screenshot.accept(id + "-driver.png");
                inSeat(client, 0, false);
                ModKeyMappings.MOVE_FORWARD.setDown(true);
                next(20);
            }
            case 3 -> {
                ModKeyMappings.MOVE_FORWARD.setDown(false);
                switchSeat(client, true);
                next(13);
            }
            case 4 -> {
                inSeat(client, 1, false);
                next(59);
            }
            case 5 -> {
                check(!loaded && shots == index && reserve == initialReserve, "no reload in vehicle");
                if (UnderbarrelClient.vehicleBlocksRifle()) check(rounds == magazine, "no hidden rifle reload");
                leave(client);
                next(35);
            }
            case 6 -> {
                check(!player.isPassenger() && !loaded && reserve == initialReserve, "dismounted");
                key(GLFW.GLFW_KEY_R, 0);
                next(65);
            }
            case 7 -> {
                check(loaded && reserve == initialReserve - 1, "reload after dismount");
                aim(client, true);
                next(25);
            }
            case 8 -> {
                zoomKey();
                next(19);
            }
            case 9 -> {
                check(UnderbarrelSight.selected(), "ladder sight selected on foot");
                board(client);
                next(22);
            }
            case 10 -> {
                screenshot.accept(id + "-aim-board.png");
                inSeat(client, 0, true);
                aim(client, false);
                next(10);
            }
            case 11 -> {
                switchSeat(client, false);
                next(17);
            }
            case 12 -> {
                screenshot.accept(id + "-passenger.png");
                inSeat(client, 1, true);
                next(15);
            }
            case 13 -> {
                check(loaded && shots == index && sounds == index && reserve == initialReserve - 1,
                        "full charge and no shots in vehicle");
                leave(client);
                next(37);
            }
            case 14 -> {
                issue(!UnderbarrelSight.selected(), "sight still active after exit");
                runForward(client, true);
                next(22);
            }
            case 15 -> {
                check(player.isSprinting() && loaded, "loaded and running");
                fireLauncher();
                board(client);
                runForward(client, false);
                next(27);
            }
            case 16 -> {
                check(player.isPassenger() && loaded && shots == index, "boarding cancels pending sprint shot");
                leave(client);
                next(35);
            }
            case 17 -> {
                check(!player.isPassenger() && loaded && shots == index, "no delayed shot after exit");
                fireLauncher();
                next(31);
            }
            case 18 -> {
                check(!loaded && shots == index + 1 && sounds == index + 1 && reserve == initialReserve - 1,
                        "exactly one shot after exit");
                check(rifleRounds(client) == initialRifleRounds, "total rifle ammunition unchanged");
                System.out.printf("UB_VEHICLE %s passed ammo and seats, input conflicts so far=%d%n", id, conflicts);
                if (++index == VEHICLES.length) {
                    check(conflicts == 0, "vehicle input conflicts " + conflicts);
                    System.out.println("UNDERBARREL PASS driver, passenger, charge, sight, boarding and dismount");
                    return true;
                }
                selectSlot(client, index);
                step = 0;
                wait = 37;
            }
        }
        return false;
    }
}

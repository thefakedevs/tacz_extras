package dev.svocraft.test.mixin;

import com.tacz.guns.client.gameplay.LocalPlayerAim;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = LocalPlayerAim.class, remap = false)
public interface AimProbe {
    @Invoker("shouldBlockAim")
    boolean testReload(GunData gun);
}

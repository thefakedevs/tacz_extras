package io.github.thefakedevs.taczextras.mixin.common;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.tacz.guns.entity.shooter.LivingEntityCrawl;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = LivingEntityCrawl.class, remap = false)
abstract class LivingEntityCrawlMixin {
    @Shadow @Final private LivingEntity shooter;
    @Shadow @Final private ShooterDataHolder data;

    // A small drop may sustain an existing crawl. Never start crawling in air.
    @ModifyExpressionValue(method = "canCrawl", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;onGround()Z"))
    private boolean taczExtras$allowSmallDrop(boolean grounded) {
        var config = TaczExtrasConfig.COMMON;
        return grounded || (data.isCrawling && config.enableCrawlPatch.get()
                && shooter.fallDistance <= config.crawlFallDistance.get());
    }
}

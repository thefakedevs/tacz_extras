package io.github.thefakedevs.taczextras.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.tacz.guns.client.gameplay.LocalPlayerCrawl;
import io.github.thefakedevs.taczextras.config.TaczExtrasConfig;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = LocalPlayerCrawl.class, remap = false)
abstract class LocalPlayerCrawlMixin {
    @Shadow @Final private LocalPlayer player;
    @Shadow private boolean isCrawling;

    @ModifyConstant(method = "crawl", constant = @Constant(intValue = 10), allow = 1)
    private int taczExtras$crawlCooldown(int original) {
        var config = TaczExtrasConfig.COMMON;
        return config.enableCrawlPatch.get() ? config.crawlCooldownTicks.get() : original;
    }

    // A small drop may sustain an existing crawl. Never start crawling in air.
    @ModifyExpressionValue(method = "canCrawl", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;onGround()Z"))
    private boolean taczExtras$allowSmallDrop(boolean grounded) {
        var config = TaczExtrasConfig.COMMON;
        return grounded || (isCrawling && config.enableCrawlPatch.get()
                && player.fallDistance <= config.crawlFallDistance.get());
    }
}

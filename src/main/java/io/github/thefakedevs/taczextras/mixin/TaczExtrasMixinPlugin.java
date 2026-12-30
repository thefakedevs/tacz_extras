package io.github.thefakedevs.taczextras.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.util.List;
import java.util.Set;

/**
 * Applies the legacy crawl overwrites only to TACZ builds that still contain the
 * old {@code setCrawlPose()} implementation (TACZ before 1.2.0). TACZ 1.2.0
 * reworked crawling and natively supports crawling without a gun, so these
 * overwrites must not be applied there.
 */
public final class TaczExtrasMixinPlugin implements IMixinConfigPlugin {
    private static final String LEGACY_CRAWL_METHOD = "setCrawlPose";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".CrawlKeyMixin")) {
            return hasMethod(targetClassName, "onCrawlPress", true);
        }
        if (mixinClassName.endsWith(".LocalPlayerCrawlMixin")
                || mixinClassName.endsWith(".LivingEntityCrawlMixin")) {
            return hasMethod(targetClassName, LEGACY_CRAWL_METHOD, false);
        }
        if (mixinClassName.endsWith(".SoundPlayManagerSoundDataMixin")) {
            return classExists("com.tacz.guns.client.resource.pojo.display.SoundData");
        }
        return true;
    }

    private static boolean classExists(String className) {
        try {
            MixinService.getService().getBytecodeProvider().getClassNode(className);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Fails open: when the target cannot be inspected the legacy behaviour is kept.
     */
    private static boolean hasMethod(String className, String name, boolean legacyEventSignature) {
        try {
            ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(className);
            for (MethodNode method : node.methods) {
                if (!method.name.equals(name)) {
                    continue;
                }
                if (!legacyEventSignature || method.desc.startsWith("(Lnet/minecraftforge/client/event/InputEvent$Key;)")) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}

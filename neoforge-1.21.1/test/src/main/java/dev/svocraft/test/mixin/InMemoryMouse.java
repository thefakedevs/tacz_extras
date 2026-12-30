package dev.svocraft.test.mixin;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(MouseHandler.class)
abstract class InMemoryMouse {
    @Shadow private boolean mouseGrabbed;
    @Inject(method="grabMouse",at=@At("HEAD"),cancellable=true)
    private void virtualGrab(CallbackInfo ci){if(!Boolean.getBoolean("svo.crouch.test"))return;mouseGrabbed=true;ci.cancel();}
    @Inject(method="releaseMouse",at=@At("HEAD"),cancellable=true)
    private void virtualRelease(CallbackInfo ci){if(!Boolean.getBoolean("svo.crouch.test"))return;mouseGrabbed=false;ci.cancel();}
}

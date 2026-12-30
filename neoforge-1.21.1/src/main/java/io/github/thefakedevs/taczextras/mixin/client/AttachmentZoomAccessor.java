package io.github.thefakedevs.taczextras.mixin.client;

import com.tacz.guns.client.resource.index.ClientAttachmentIndex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ClientAttachmentIndex.class, remap = false)
public interface AttachmentZoomAccessor {
    // TaCZ Additions replaces getZoom() with a one-element array during continuous zoom.
    @Accessor("zoom")
    float[] taczExtras$zoomSteps();
}

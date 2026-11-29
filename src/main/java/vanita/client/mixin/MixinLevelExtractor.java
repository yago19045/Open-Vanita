package vanita.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import vanita.client.impl.modules.categories.render.Chams;
import vanita.client.impl.util.render.chams.ChamsBloom;
import vanita.client.impl.util.render.chams.ChamsRenderTypes;
import vanita.client.impl.util.render.chams.ChamsWireframe;
import vanita.client.impl.modules.categories.render.LogoutSpots;
import vanita.client.impl.util.render.chams.PopGhosts;
import vanita.client.impl.util.render.shader.NameTagOverlay;

/** 26.3 moved the level's extraction out of LevelRenderer: opens and closes the frame for the Vanita render hooks. */
@Mixin(LevelExtractor.class)
public class MixinLevelExtractor {

    /**
     * Opens the frame right before extractVisibleEntities, after the camera and the player's state. Entity
     * extraction refills the Shader's nametag list and decides every Chams style of the frame.
     */
    @Inject(method = "extract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractVisibleEntities(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/renderer/state/level/LevelRenderState;)V"))
    private void vanita$beginExtraction(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        Chams.setExtracting(true);
        // The models of LogoutSpots are drawn in Chams too, with the Chams module off as well.
        ChamsRenderTypes.beginFrame(Chams.active() || LogoutSpots.modelsShown());
        ChamsWireframe.beginFrame();
        ChamsBloom.beginFrame();
        PopGhosts.drain(worldPartialTicks);
        // Last: the Pop ghosts above are extracted too, and their nametags must not reach the Shader's list.
        NameTagOverlay.beginFrame();
    }

    /**
     * The extraction's world part is over (the world border comes after the entities): the GUI previews extracted later
     * in the frame (inventory, mount screens) get no Chams.
     */
    @Inject(method = "extract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/WorldBorderRenderer;extract(Lnet/minecraft/world/level/border/WorldBorder;FLnet/minecraft/world/phys/Vec3;DLnet/minecraft/client/renderer/state/level/WorldBorderRenderState;)V",
            shift = At.Shift.AFTER))
    private void vanita$endExtraction(DeltaTracker deltaTracker, Camera camera, float worldPartialTicks, CallbackInfo ci) {
        Chams.setExtracting(false);
    }
}

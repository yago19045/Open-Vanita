package vanita.client.mixin;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.core.BlockPos;
import vanita.client.impl.irc.IrcBadge;
import vanita.client.impl.modules.categories.client.IRC;
import vanita.client.impl.modules.categories.render.Ambience;
import vanita.client.impl.modules.categories.render.Chams;
import vanita.client.impl.modules.categories.render.NoRender;
import vanita.client.impl.modules.categories.render.Shader;
import vanita.client.impl.util.render.chams.ChamsHolder;
import vanita.client.impl.util.render.chams.ChamsStyle;
import vanita.client.impl.util.render.shader.NameTagOverlay;

/** Marks Shader targets for vanilla's outline (glowing) silhouette pass and decides each entity's Chams style. */
@Mixin(EntityRenderer.class)
public class MixinEntityRenderer {

    /** Ambience Sky: entities get at least LightLevel sky light. */
    @Inject(method = "getSkyLightLevel", at = @At("RETURN"), cancellable = true)
    private void vanita$ambienceSky(Entity entity, BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        if (Ambience.brightnessMode() == Ambience.Brightness.Sky) {
            cir.setReturnValue(Math.max(Ambience.INSTANCE.lightLevel.get().intValue(), cir.getReturnValueI()));
        }
    }

    /** NoRender ItemNames: a hologram over a dropped item is not drawn at all. */
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void vanita$hideItemHologram(Entity entity, Frustum frustum, double x, double y, double z, float partialTicks, CallbackInfoReturnable<Boolean> cir) {
        if (!(entity instanceof ItemEntity) && NoRender.hidesItemLabel(entity)) cir.setReturnValue(false);
    }

    /** Chams Culling: an enabled target past its Chams range is not drawn at all. */
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void vanita$chamsCulling(Entity entity, Frustum frustum, double x, double y, double z, float partialTicks, CallbackInfoReturnable<Boolean> cir) {
        if (Chams.active() && Chams.INSTANCE.culls(entity, x, y, z)) cir.setReturnValue(false);
    }

    /** NoRender ItemNames: the dropped item keeps its model and loses its name. Before the Shader takes the name. */
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void vanita$hideItemName(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        if (entity instanceof ItemEntity && state.nameTag != null && NoRender.hidesItemLabel(entity)) state.nameTag = null;
    }

    /** IRC: the Vanita moon before the name of who is online. Before the Shader takes the name. */
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void vanita$ircBadge(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        if (entity instanceof Player player && state.nameTag != null && IRC.showsLogo(player.getUUID())) {
            state.nameTag = IrcBadge.prefixed(state.nameTag);
        }
    }

    /**
     * EntityRenderer.extractRenderState is the only writer of outlineColor, nameTag, scoreText and
     * distanceToCameraSq, so TAIL sees them final.
     */
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void vanita$shaderTarget(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        if (!Shader.active() || state.isInvisible) return;
        if (!Shader.INSTANCE.wants(entity, state.distanceToCameraSq)) return;
        // Any non-zero colour works: the Shader passes only read the silhouette's alpha.
        state.outlineColor = 0xFFFFFF;
        // Entities with a score line stay fully vanilla: vanilla's lift of the name above the score
        // lives inside the score branch, so capturing only the name would collide on the same anchor.
        if (Shader.INSTANCE.nameTags.get() && state.nameTag != null && state.nameTagAttachment != null
                && state.scoreText == null) {
            Vec3 attachment = state.nameTagAttachment;
            // Vanilla draws the tag half a block above its attachment point.
            NameTagOverlay.add(state.nameTag,
                    new Vec3(state.x + attachment.x, state.y + attachment.y + 0.5, state.z + attachment.z));
            state.nameTag = null;
        }
    }

    /** Written every time, null included, so a style never outlives the extraction that decided it. */
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void vanita$chamsStyle(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
        ChamsStyle style = Chams.active() && Chams.extracting() && !state.isInvisible ? Chams.INSTANCE.style(entity, state.distanceToCameraSq) : null;
        ((ChamsHolder) state).vanita$setChams(style);
    }
}

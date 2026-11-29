package vanita.client.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {
    /**
     * The persistent outline target field. Not the entityOutlineTarget() method, which reads the
     * frame-graph handle and returns null once renderLevel has cleared the target bundle (targets.clear()).
     */
    @Accessor("entityOutlineTarget")
    RenderTarget getEntityOutlineTargetField();
}

package vanita.client.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Screenshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import vanita.client.impl.modules.categories.misc.ExtraScreenshot;

import java.util.function.Consumer;

/** ExtraScreenshot: sees every screenshot taken with the key, and can keep it out of the folder. */
@Mixin(Screenshot.class)
public abstract class MixinScreenshot {

    @ModifyArg(method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Screenshot;takeScreenshot(Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V"),
            index = 2)
    private static Consumer<NativeImage> vanita$capture(Consumer<NativeImage> save) {
        return image -> {
            ExtraScreenshot.capture(image);
            if (ExtraScreenshot.keepsFile()) save.accept(image);
            else image.close();
        };
    }
}

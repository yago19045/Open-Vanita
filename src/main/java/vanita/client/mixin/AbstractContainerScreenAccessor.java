package vanita.client.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** AutoRegear: where the container panel is, to put its Regear button beside it. */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
    @Accessor("leftPos")
    int vanita$leftPos();

    @Accessor("topPos")
    int vanita$topPos();

    @Accessor("imageWidth")
    int vanita$imageWidth();
}

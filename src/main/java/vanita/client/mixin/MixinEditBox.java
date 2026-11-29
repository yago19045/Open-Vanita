package vanita.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import vanita.client.impl.gui.splash.VanitaMenus;

/** Text fields in Minecraft's menus measure and draw with the menu font, so the cursor stays under the text.
 * Reads of the field only: the constructor writes it. */
@Mixin(EditBox.class)
public abstract class MixinEditBox {

    @ModifyExpressionValue(method = "*", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/gui/components/EditBox;font:Lnet/minecraft/client/gui/Font;",
            opcode = Opcodes.GETFIELD))
    private Font vanita$menuFont(Font font) {
        return VanitaMenus.font(font);
    }
}

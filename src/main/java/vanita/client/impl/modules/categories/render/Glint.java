package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import vanita.client.EntryPoint;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.chams.ShineMatrix;
import vanita.client.mixin.AbstractTextureAccessor;

import java.awt.Color;
import java.io.InputStream;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Zio's Glint: the enchantment glint drawn with the shine texture, in a chosen colour and spread, and items that never
 * or always glint.
 *
 * <p>In 26.3 an item's glint is drawn in the item's own pass (item.fsh adds the square of the glint sample), so the
 * colour cannot be a ColorModulator as in Zio: the shine texture is tinted instead, by the square root of the colour,
 * so the squared result comes out in the picked colour. It replaces both vanilla glint textures (item and armour).</p>
 */
@AutoService(Module.class)
public class Glint extends Module {
    public final ColorSetting color = color("Color", "Colour of the glint; alpha sets how bright", new Color(255, 255, 255, 255), true);
    public final NumberSetting spread = num("Spread", "Size of the glint texture", 1, 5, 1, 1);
    public final RegistryListSetting never = items("Never", "Items that never glint, even when enchanted");
    public final RegistryListSetting always = items("Always", "Items that always glint, even when not enchanted");

    private static final Identifier SHINE = Identifier.fromNamespaceAndPath(EntryPoint.MOD_ID, "textures/glint/shine.png");
    private static final Identifier TINTED = Identifier.fromNamespaceAndPath(EntryPoint.MOD_ID, "glint/tinted");
    private static final Identifier GLINT_ITEM = Identifier.withDefaultNamespace("textures/misc/enchanted_glint_item.png");
    private static final Identifier GLINT_ARMOR = Identifier.withDefaultNamespace("textures/misc/enchanted_glint_armor.png");

    private static NativeImage base;
    private static DynamicTexture tinted;
    private static boolean failed;
    private static int tintedArgb;

    public Glint() {
        super("Glint", "Colour, spread and per item control of the enchantment glint", Category.RENDER);
    }

    private static Glint active() {
        Glint module = Manager.MODULE.get(Glint.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** MixinItemStack.hasFoil: true or false to force the glint of {@code item}, or null to keep vanilla's. */
    public static Boolean foil(ItemStack stack) {
        Glint module = active();
        if (module == null) return null;
        Item item = stack.getItem();
        if (module.never.contains(item)) return false;
        if (module.always.contains(item)) return true;
        return null;
    }

    /** MixinTextureTransform: what vanilla's glint scale is multiplied by; Spread 1 keeps it. */
    public static float scaleMultiplier() {
        Glint module = active();
        return module == null ? 1.0f : ShineMatrix.scale(module.spread.getInt()) * 6.25f;
    }

    /** MixinRenderSetup: the texture to bind in place of {@code location}, or null to keep it. */
    public static AbstractTexture texture(Identifier location) {
        if (!GLINT_ITEM.equals(location) && !GLINT_ARMOR.equals(location)) return null;
        Glint module = active();
        if (module == null || failed) return null;
        int argb = module.color.getRGB();
        try {
            if (base == null) {
                try (InputStream in = MC.getResourceManager().getResource(SHINE).orElseThrow().open()) {
                    base = NativeImage.read(in);
                }
            }
            if (tinted == null) {
                tinted = new DynamicTexture(() -> "vanita glint", base.getWidth(), base.getHeight(), false);
                // Vanilla's glint repeats across the model and is sampled smoothly (blur in its mcmeta).
                ((AbstractTextureAccessor) tinted).setSampler(RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
                MC.getTextureManager().register(TINTED, tinted);
                tint(argb);
            } else if (argb != tintedArgb) {
                tint(argb);
            }
        } catch (Exception e) {
            failed = true;
            Log.error("Glint texture {} could not be loaded; the vanilla glint is kept", SHINE);
            return null;
        }
        return tinted;
    }

    private static void tint(int argb) {
        // The shaders add the square of the sample, so the tint is the square root of the colour; alpha scales it all.
        float strength = (float) Math.sqrt(((argb >>> 24) & 0xFF) / 255.0);
        float r = (float) Math.sqrt(((argb >> 16) & 0xFF) / 255.0) * strength;
        float g = (float) Math.sqrt(((argb >> 8) & 0xFF) / 255.0) * strength;
        float b = (float) Math.sqrt((argb & 0xFF) / 255.0) * strength;
        NativeImage pixels = tinted.getPixels();
        for (int y = 0; y < base.getHeight(); y++) {
            for (int x = 0; x < base.getWidth(); x++) {
                int p = base.getPixel(x, y);
                int a = (p >>> 24) & 0xFF;
                int pr = Math.round(((p >> 16) & 0xFF) * r);
                int pg = Math.round(((p >> 8) & 0xFF) * g);
                int pb = Math.round((p & 0xFF) * b);
                pixels.setPixel(x, y, a << 24 | pr << 16 | pg << 8 | pb);
            }
        }
        tinted.upload();
        tintedArgb = argb;
    }
}

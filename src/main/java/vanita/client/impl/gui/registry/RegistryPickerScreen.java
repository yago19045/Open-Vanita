package vanita.client.impl.gui.registry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Block;
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.EntryPoint;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.Sounds;
import vanita.client.impl.setting.settings.RegistryListSetting;
import vanita.client.impl.util.render.Shapes;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Picker for a {@link RegistryListSetting}: every block (or item) on the left, the picked ones on the right, each
 * with its icon and name. Clicking an entry moves it to the other side; the search filters both. Esc goes back to
 * the screen that opened it.
 */
public class RegistryPickerScreen extends Screen {

    private record Entry(String id, String name, ItemStack icon) {}

    private static final int PAD = 8;
    private static final int ROW = 18;
    private static final int SEARCH = 16;
    private static final int COLUMN_HEADER = 14;

    private static final int PANEL = 0xF0141418;
    private static final int COLUMN = 0xFF1D1D23;
    private static final int FIELD = 0xFF26262E;
    private static final int HOVER = 0x22FFFFFF;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int DIM = 0xFF9A9AA6;

    private final RegistryListSetting setting;
    private final Screen parent;
    private final List<Entry> entries = new ArrayList<>();
    private final Map<String, Entry> byId = new HashMap<>();

    private String query = "";
    private float leftScroll;
    private float rightScroll;
    /** Hover sound: the row under the cursor last frame, as column * 1_000_000 + index; -1 for none. */
    private int hoveredRow = -1;
    private int hoverThisFrame = -1;

    // Layout and lists of the last frame, for clicks and scrolling.
    private float leftX, rightX, columnWidth, listTop, listBottom;
    private float clearX, clearY, clearX2, clearY2;
    private List<Entry> left = List.of();
    private List<Entry> right = List.of();

    public RegistryPickerScreen(RegistryListSetting setting, Screen parent) {
        super(Component.literal(EntryPoint.MOD_ID + "-picker"));
        this.setting = setting;
        this.parent = parent;
        // Opened from the title screen, items have no components yet: no ItemStack can be made, so the rows go
        // without icons and take their names from the translation keys.
        boolean stacks = Items.STONE.builtInRegistryHolder().areComponentsBound();
        if (setting.getRegistry() == RegistryListSetting.Registry.BLOCKS) {
            for (Block block : BuiltInRegistries.BLOCK) {
                if (block.defaultBlockState().isAir()) continue;
                Item item = block.asItem();
                add(BuiltInRegistries.BLOCK.getKey(block).toString(), block.getName().getString(),
                        item == Items.AIR || !stacks ? ItemStack.EMPTY : new ItemStack(item));
            }
        } else if (setting.getRegistry() == RegistryListSetting.Registry.POTIONS) {
            // A splash potion of each: long and strong variants share a name, so the id's prefix tells them apart.
            BuiltInRegistries.POTION.listElements().forEach(potion -> {
                String id = potion.key().identifier().toString();
                String path = potion.key().identifier().getPath();
                String suffix = path.startsWith("strong_") ? " II" : path.startsWith("long_") ? " +" : "";
                if (!stacks) {
                    String key = "item.minecraft.splash_potion.effect." + potion.value().name();
                    add(id, Component.translatable(key).getString() + suffix, ItemStack.EMPTY);
                    return;
                }
                ItemStack stack = new ItemStack(Items.SPLASH_POTION);
                stack.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
                add(id, stack.getHoverName().getString() + suffix, stack);
            });
        } else {
            for (Item item : BuiltInRegistries.ITEM) {
                if (item == Items.AIR) continue;
                String id = BuiltInRegistries.ITEM.getKey(item).toString();
                if (!stacks) {
                    add(id, Component.translatable(item.getDescriptionId()).getString(), ItemStack.EMPTY);
                    continue;
                }
                ItemStack stack = new ItemStack(item);
                add(id, stack.getHoverName().getString(), stack);
            }
        }
        entries.sort(Comparator.comparing(e -> e.name().toLowerCase(Locale.ROOT)));
    }

    private void add(String id, String name, ItemStack icon) {
        Entry entry = new Entry(id, name, icon);
        entries.add(entry);
        byId.put(id, entry);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, width, height, 0x88000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        int fh = Manager.FONT.height();
        float pw = Math.min(width - 32, 440);
        float ph = Math.min(height - 32, 320);
        float x0 = (width - pw) / 2f;
        float y0 = (height - ph) / 2f;
        Shapes.rounded(ctx, x0, y0, x0 + pw, y0 + ph, 6, PANEL);

        String what = setting.getRegistry().label();
        String title = (setting.getModule() != null ? setting.getModule().getName() + " - " : "") + setting.getName();
        Manager.FONT.draw(ctx, title, x0 + PAD, y0 + PAD, TEXT, false);
        String hint = "Click to move  |  Esc to go back";
        Manager.FONT.draw(ctx, hint, x0 + pw - PAD - Manager.FONT.width(hint), y0 + PAD, DIM, false);

        float sy = y0 + PAD + fh + 6;
        Shapes.rounded(ctx, x0 + PAD, sy, x0 + pw - PAD, sy + SEARCH, 3, FIELD);
        boolean caret = System.currentTimeMillis() / 500 % 2 == 0;
        String shown = query.isEmpty() ? "Search " + what + "..." : query + (caret ? "_" : "");
        Manager.FONT.draw(ctx, shown, x0 + PAD + 4, sy + (SEARCH - fh) / 2f + 1, query.isEmpty() ? DIM : TEXT, false);

        String q = query.toLowerCase(Locale.ROOT);
        List<Entry> available = new ArrayList<>();
        for (Entry e : entries) {
            if (!setting.contains(e.id()) && matches(e, q)) available.add(e);
        }
        List<Entry> picked = new ArrayList<>();
        for (String id : setting.get()) {
            Entry e = byId.getOrDefault(id, new Entry(id, id, ItemStack.EMPTY));
            if (matches(e, q)) picked.add(e);
        }
        left = available;
        right = picked;

        columnWidth = (pw - PAD * 3) / 2f;
        leftX = x0 + PAD;
        rightX = leftX + columnWidth + PAD;
        float headerY = sy + SEARCH + 8;
        listTop = headerY + COLUMN_HEADER;
        listBottom = y0 + ph - PAD;

        Manager.FONT.draw(ctx, "All " + what + " (" + available.size() + ")", leftX, headerY, DIM, false);
        Manager.FONT.draw(ctx, "Selected (" + setting.size() + ")", rightX, headerY, DIM, false);
        String clear = "Clear";
        clearX = rightX + columnWidth - Manager.FONT.width(clear);
        clearY = headerY - 2;
        clearX2 = rightX + columnWidth;
        clearY2 = headerY + fh;
        boolean overClear = mouseX >= clearX && mouseX < clearX2 && mouseY >= clearY && mouseY < clearY2;
        int accent = accent();
        Manager.FONT.draw(ctx, clear, clearX, headerY, overClear ? accent : DIM, false);

        hoverThisFrame = -1;
        leftScroll = drawColumn(ctx, available, leftX, leftScroll, mouseX, mouseY, "Nothing found");
        rightScroll = drawColumn(ctx, picked, rightX, rightScroll, mouseX, mouseY,
                setting.isEmpty() ? "Click " + what + " on the left" : "Nothing found");
        if (hoverThisFrame != -1 && hoverThisFrame != hoveredRow) Sounds.trigger(Sounds.Event.HOVER);
        hoveredRow = hoverThisFrame;
    }

    /** Draws one list and returns its scroll, clamped to what the list can scroll. */
    private float drawColumn(GuiGraphicsExtractor ctx, List<Entry> list, float x, float scroll, int mouseX, int mouseY, String empty) {
        float height = listBottom - listTop;
        float max = Math.max(0, list.size() * ROW - height);
        scroll = Math.max(0, Math.min(scroll, max));
        Shapes.rounded(ctx, x, listTop, x + columnWidth, listBottom, 4, COLUMN);
        int fh = Manager.FONT.height();
        if (list.isEmpty()) {
            Manager.FONT.draw(ctx, empty, x + 6, listTop + 6, DIM, false);
            return scroll;
        }

        ctx.enableScissor(Math.round(x), Math.round(listTop), Math.round(x + columnWidth), Math.round(listBottom));
        int first = (int) (scroll / ROW);
        int last = Math.min(list.size(), (int) Math.ceil((scroll + height) / ROW));
        boolean inColumn = mouseX >= x && mouseX < x + columnWidth && mouseY >= listTop && mouseY < listBottom;
        for (int i = first; i < last; i++) {
            Entry e = list.get(i);
            float ry = listTop + i * ROW - scroll;
            if (inColumn && mouseY >= ry && mouseY < ry + ROW) hoverThisFrame = (x == leftX ? 0 : 1_000_000) + i;
            if (inColumn && mouseY >= ry && mouseY < ry + ROW) ctx.fill(Math.round(x), Math.round(ry), Math.round(x + columnWidth), Math.round(ry + ROW), HOVER);
            if (!e.icon().isEmpty()) ctx.item(e.icon(), Math.round(x + 3), Math.round(ry + 1));
            Manager.FONT.draw(ctx, e.name(), x + 23, ry + (ROW - fh) / 2f + 1, TEXT, false);
        }
        ctx.disableScissor();

        if (max > 0) {
            float barHeight = Math.max(12, height * height / (list.size() * ROW));
            float barY = listTop + (height - barHeight) * (scroll / max);
            Shapes.rounded(ctx, x + columnWidth - 4, barY + 1, x + columnWidth - 1.5f, barY + barHeight - 1, 1.25f, 0x60FFFFFF);
        }
        return scroll;
    }

    private static boolean matches(Entry e, String q) {
        return q.isEmpty() || e.name().toLowerCase(Locale.ROOT).contains(q) || e.id().contains(q);
    }

    private static int accent() {
        Color theme = GUI.INSTANCE.theme.get();
        return new Color(theme.getRed(), theme.getGreen(), theme.getBlue()).getRGB();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return true;
        double mx = event.x();
        double my = event.y();
        if (mx >= clearX && mx < clearX2 && my >= clearY && my < clearY2) {
            setting.clear();
            return true;
        }
        if (my < listTop || my >= listBottom) return true;
        if (mx >= leftX && mx < leftX + columnWidth) {
            Entry e = at(left, my, leftScroll);
            if (e != null) setting.add(e.id());
        } else if (mx >= rightX && mx < rightX + columnWidth) {
            Entry e = at(right, my, rightScroll);
            if (e != null) setting.remove(e.id());
        }
        return true;
    }

    private Entry at(List<Entry> list, double my, float scroll) {
        int index = (int) ((my - listTop + scroll) / ROW);
        return index >= 0 && index < list.size() ? list.get(index) : null;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        float step = (float) vertical * ROW * 3;
        if (mouseX < rightX) leftScroll -= step;
        else rightScroll -= step;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        switch (event.key()) {
            case InputConstants.KEY_ESCAPE -> onClose();
            case InputConstants.KEY_BACKSPACE -> {
                if (!query.isEmpty()) query = query.substring(0, query.length() - 1);
                leftScroll = rightScroll = 0;
            }
            default -> {
            }
        }
        return true;
    }

    /** SDL only sends typed characters while text input is on; vanilla turns it on just for a focused EditBox. Gui.setScreen turns it off again. */
    @Override
    public void added() {
        super.added();
        Minecraft.getInstance().textInputManager().startTextInput(this);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (event.codepoint() >= 32) {
            query += Character.toString(event.codepoint());
            leftScroll = rightScroll = 0;
        }
        return true;
    }
}

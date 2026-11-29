package vanita.client.impl.gui.kits;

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
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.EntryPoint;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.kits.KitList;
import vanita.client.impl.management.managers.KitManager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.Sounds;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.render.Shapes;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * AutoRegear's KitRoom: builds or edits a kit without having the items. The saved kits on the left, the kit's 36
 * inventory slots in the middle (main inventory above, hotbar below), every item on the right. Clicking an item puts
 * it on the cursor; clicking a slot puts it down, trading places with what the slot held (shift keeps the item on
 * the cursor); right click empties a slot. Hovering an item shows its tooltip, with a potion's effects. Save stores the kit under the name typed above the slots and loads it.
 */
public class KitRoomScreen extends Screen {

    private record Entry(String key, String name, ItemStack icon) {}

    private enum Focus { NAME, SEARCH }

    private static final int PAD = 8;
    private static final int SLOT = 18;
    private static final int FIELD_HEIGHT = 16;
    private static final int KITS_WIDTH = 96;
    private static final int KIT_ROW = 14;
    private static final int HOTBAR_GAP = 4;
    private static final int GRID_WIDTH = 9 * SLOT;
    private static final int NAME_LIMIT = 32;
    private static final String[] BUTTONS = {"Save", "Inventory", "Clear"};

    private static final int PANEL = 0xF0141418;
    private static final int COLUMN = 0xFF1D1D23;
    private static final int FIELD = 0xFF26262E;
    private static final int SLOT_BG = 0xFF2B2B34;
    private static final int HOVER = 0x22FFFFFF;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int DIM = 0xFF9A9AA6;
    private static final int ERROR = 0xFFFF5555;

    private final Screen parent;
    private final List<Entry> palette = new ArrayList<>();
    private final Map<String, ItemStack> icons = new HashMap<>();
    private final String[] slots = new String[KitList.SLOTS];

    private String name = "";
    private String query = "";
    private Focus focus = Focus.SEARCH;
    /** The kit key on the cursor; "" for none. */
    private String held = "";
    private String status = "";
    private int statusColor = DIM;
    private float kitScroll;
    private float paletteScroll;
    private int hovered = -1;

    // Layout and lists of the last frame, for clicks and scrolling.
    private float kitsX, kitsTop, kitsBottom;
    private float nameX, fieldY, searchX, searchWidth;
    private float gridX, gridY;
    private float buttonsY, buttonWidth;
    private float paletteX, paletteTop, paletteBottom;
    private int columns = 1;
    private List<Entry> shown = List.of();
    private List<String> kits = List.of();

    public KitRoomScreen(Screen parent) {
        super(Component.literal(EntryPoint.MOD_ID + "-kitroom"));
        this.parent = parent;
        Arrays.fill(slots, "");
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) continue;
            if (item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION || item == Items.TIPPED_ARROW) {
                BuiltInRegistries.POTION.listElements().forEach(potion -> {
                    ItemStack stack = new ItemStack(item);
                    stack.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
                    add(stack);
                });
            } else {
                add(new ItemStack(item));
            }
        }
        Manager.KIT.active().ifPresent(this::open);
    }

    private void add(ItemStack stack) {
        palette.add(new Entry(KitManager.key(stack), stack.getHoverName().getString(), stack));
    }

    private void open(String kit) {
        Manager.KIT.get(kit).ifPresent(keys -> {
            for (int i = 0; i < KitList.SLOTS; i++) slots[i] = keys.get(i);
            name = Manager.KIT.find(kit).orElse(kit);
            say("Editing " + name, DIM);
        });
    }

    private ItemStack icon(String key) {
        return icons.computeIfAbsent(key, KitManager::icon);
    }

    private void say(String message, int color) {
        status = message;
        statusColor = color;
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
        float pw = Math.min(width - 32, 520);
        float ph = Math.min(height - 32, 300);
        float x0 = (width - pw) / 2f;
        float y0 = (height - ph) / 2f;
        Shapes.rounded(ctx, x0, y0, x0 + pw, y0 + ph, 6, PANEL);
        int accent = accent();
        int hoverNow = -1;
        String hoveredName = null;
        ItemStack hoveredStack = null;

        Manager.FONT.draw(ctx, "Kit Room", x0 + PAD, y0 + PAD, TEXT, false);
        String hint = "Left: place  |  Right: empty  |  Esc: back";
        Manager.FONT.draw(ctx, hint, x0 + pw - PAD - Manager.FONT.width(hint), y0 + PAD, DIM, false);
        fieldY = y0 + PAD + fh + 6;

        // Kits.
        kitsX = x0 + PAD;
        kitsTop = fieldY;
        kitsBottom = y0 + ph - PAD;
        kits = new ArrayList<>();
        kits.add(null);
        kits.addAll(Manager.KIT.names());
        Shapes.rounded(ctx, kitsX, kitsTop, kitsX + KITS_WIDTH, kitsBottom, 4, COLUMN);
        kitScroll = Math.max(0, Math.min(kitScroll, Math.max(0, kits.size() * KIT_ROW - (kitsBottom - kitsTop - 4))));
        String active = Manager.KIT.active().orElse(null);
        ctx.enableScissor(Math.round(kitsX), Math.round(kitsTop), Math.round(kitsX + KITS_WIDTH), Math.round(kitsBottom));
        for (int i = 0; i < kits.size(); i++) {
            float ry = kitsTop + 2 + i * KIT_ROW - kitScroll;
            if (ry + KIT_ROW < kitsTop || ry > kitsBottom) continue;
            boolean over = inside(mouseX, mouseY, kitsX, ry, kitsX + KITS_WIDTH, ry + KIT_ROW) && mouseY >= kitsTop && mouseY < kitsBottom;
            if (over) {
                ctx.fill(Math.round(kitsX), Math.round(ry), Math.round(kitsX + KITS_WIDTH), Math.round(ry + KIT_ROW), HOVER);
                hoverNow = 100 + i;
            }
            String kit = kits.get(i);
            String label = kit == null ? "+ New kit" : trim(kit, KITS_WIDTH - 10);
            int color = kit == null ? DIM : kit.equals(active) ? accent : TEXT;
            Manager.FONT.draw(ctx, label, kitsX + 5, ry + (KIT_ROW - fh) / 2f + 1, color, false);
        }
        ctx.disableScissor();

        // Name and slots.
        nameX = kitsX + KITS_WIDTH + PAD;
        drawField(ctx, nameX, GRID_WIDTH, name, "Kit name...", focus == Focus.NAME);
        gridX = nameX;
        gridY = fieldY + FIELD_HEIGHT + 8;
        for (int i = 0; i < KitList.SLOTS; i++) {
            float sx = slotX(i), sy = slotY(i);
            Shapes.rounded(ctx, sx, sy, sx + SLOT - 1, sy + SLOT - 1, 2, SLOT_BG);
            boolean over = inside(mouseX, mouseY, sx, sy, sx + SLOT, sy + SLOT);
            if (over) {
                ctx.fill(Math.round(sx), Math.round(sy), Math.round(sx + SLOT - 1), Math.round(sy + SLOT - 1), HOVER);
                hoverNow = 200 + i;
            }
            ItemStack stack = icon(slots[i]);
            if (!stack.isEmpty()) {
                ctx.item(stack, Math.round(sx) + 1, Math.round(sy) + 1);
                if (over) {
                    hoveredName = stack.getHoverName().getString();
                    hoveredStack = stack;
                }
            }
        }
        buttonsY = gridY + 4 * SLOT + HOTBAR_GAP + 8;
        buttonWidth = (GRID_WIDTH - 2 * 4) / 3f;
        for (int b = 0; b < BUTTONS.length; b++) {
            float bx = gridX + b * (buttonWidth + 4);
            boolean over = inside(mouseX, mouseY, bx, buttonsY, bx + buttonWidth, buttonsY + FIELD_HEIGHT);
            if (over) hoverNow = 300 + b;
            Shapes.rounded(ctx, bx, buttonsY, bx + buttonWidth, buttonsY + FIELD_HEIGHT, 3, FIELD);
            String label = BUTTONS[b];
            Manager.FONT.draw(ctx, label, bx + (buttonWidth - Manager.FONT.width(label)) / 2f,
                    buttonsY + (FIELD_HEIGHT - fh) / 2f + 1, over ? accent : TEXT, false);
        }
        if (!status.isEmpty()) {
            Manager.FONT.draw(ctx, trim(status, GRID_WIDTH), gridX, buttonsY + FIELD_HEIGHT + 6, statusColor, false);
        }

        // Items.
        searchX = gridX + GRID_WIDTH + PAD;
        searchWidth = x0 + pw - PAD - searchX;
        drawField(ctx, searchX, searchWidth, query, "Search items...", focus == Focus.SEARCH);
        paletteX = searchX;
        paletteTop = fieldY + FIELD_HEIGHT + 6;
        paletteBottom = y0 + ph - PAD - fh - 4;
        Shapes.rounded(ctx, paletteX, paletteTop, paletteX + searchWidth, paletteBottom, 4, COLUMN);
        String q = query.toLowerCase(Locale.ROOT);
        List<Entry> list = new ArrayList<>();
        for (Entry e : palette) {
            if (q.isEmpty() || e.name().toLowerCase(Locale.ROOT).contains(q) || e.key().contains(q)) list.add(e);
        }
        shown = list;
        columns = Math.max(1, (int) ((searchWidth - 4) / SLOT));
        float area = paletteBottom - paletteTop - 4;
        int rows = (list.size() + columns - 1) / columns;
        float max = Math.max(0, rows * SLOT - area);
        paletteScroll = Math.max(0, Math.min(paletteScroll, max));
        ctx.enableScissor(Math.round(paletteX), Math.round(paletteTop), Math.round(paletteX + searchWidth), Math.round(paletteBottom));
        int first = (int) (paletteScroll / SLOT) * columns;
        int last = Math.min(list.size(), (int) Math.ceil((paletteScroll + area) / SLOT) * columns + columns);
        boolean inPalette = inside(mouseX, mouseY, paletteX, paletteTop, paletteX + searchWidth, paletteBottom);
        for (int i = first; i < last; i++) {
            float ex = paletteX + 2 + (i % columns) * SLOT;
            float ey = paletteTop + 2 + (i / columns) * SLOT - paletteScroll;
            Entry e = list.get(i);
            if (inPalette && inside(mouseX, mouseY, ex, ey, ex + SLOT, ey + SLOT)) {
                ctx.fill(Math.round(ex), Math.round(ey), Math.round(ex + SLOT), Math.round(ey + SLOT), HOVER);
                hoveredName = e.name();
                hoveredStack = e.icon();
                hoverNow = 1000 + i;
            }
            ctx.item(e.icon(), Math.round(ex) + 1, Math.round(ey) + 1);
        }
        ctx.disableScissor();
        if (list.isEmpty()) Manager.FONT.draw(ctx, "Nothing found", paletteX + 6, paletteTop + 6, DIM, false);
        if (max > 0) {
            float barHeight = Math.max(12, area * area / (rows * SLOT));
            float barY = paletteTop + 2 + (area - barHeight) * (paletteScroll / max);
            Shapes.rounded(ctx, paletteX + searchWidth - 4, barY, paletteX + searchWidth - 1.5f, barY + barHeight, 1.25f, 0x60FFFFFF);
        }
        String info = hoveredName != null ? hoveredName : list.size() + " items  |  Shift click: first empty slot";
        Manager.FONT.draw(ctx, trim(info, searchWidth), paletteX, paletteBottom + 4, hoveredName != null ? TEXT : DIM, false);

        if (hoverNow != -1 && hoverNow != hovered) Sounds.trigger(Sounds.Event.HOVER);
        hovered = hoverNow;
        if (!held.isEmpty()) ctx.item(icon(held), mouseX - 8, mouseY - 8);
        // The item's own tooltip: a potion's or tipped arrow's effects, level and duration tell the variants apart.
        else if (hoveredStack != null) ctx.setTooltipForNextFrame(font, hoveredStack, mouseX, mouseY);
    }

    private void drawField(GuiGraphicsExtractor ctx, float x, float w, String text, String placeholder, boolean focused) {
        int fh = Manager.FONT.height();
        Shapes.rounded(ctx, x, fieldY, x + w, fieldY + FIELD_HEIGHT, 3, FIELD);
        boolean caret = focused && System.currentTimeMillis() / 500 % 2 == 0;
        String shown = text.isEmpty() && !focused ? placeholder : text + (caret ? "_" : "");
        Manager.FONT.draw(ctx, trim(shown, w - 8), x + 4, fieldY + (FIELD_HEIGHT - fh) / 2f + 1,
                text.isEmpty() && !focused ? DIM : TEXT, false);
    }

    private float slotX(int slot) {
        int column = slot < 9 ? slot : (slot - 9) % 9;
        return gridX + column * SLOT;
    }

    private float slotY(int slot) {
        return slot < 9 ? gridY + 3 * SLOT + HOTBAR_GAP : gridY + ((slot - 9) / 9) * SLOT;
    }

    private int slotAt(double mx, double my) {
        for (int i = 0; i < KitList.SLOTS; i++) {
            if (inside(mx, my, slotX(i), slotY(i), slotX(i) + SLOT, slotY(i) + SLOT)) return i;
        }
        return -1;
    }

    /** {@code text} cut with "..." to fit {@code max} pixels. */
    private static String trim(String text, float max) {
        if (Manager.FONT.width(text) <= max) return text;
        String cut = text;
        while (!cut.isEmpty() && Manager.FONT.width(cut + "...") > max) cut = cut.substring(0, cut.length() - 1);
        return cut + "...";
    }

    private static boolean inside(double mx, double my, float x1, float y1, float x2, float y2) {
        return mx >= x1 && mx < x2 && my >= y1 && my < y2;
    }

    private static int accent() {
        Color theme = GUI.INSTANCE.theme.get();
        return new Color(theme.getRed(), theme.getGreen(), theme.getBlue()).getRGB();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        double mx = event.x();
        double my = event.y();
        int slot = slotAt(mx, my);
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            if (slot >= 0) slots[slot] = "";
            else held = "";
            return true;
        }
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return true;
        if (slot >= 0) {
            clickSlot(slot, event.hasShiftDown());
            return true;
        }
        if (inside(mx, my, nameX, fieldY, nameX + GRID_WIDTH, fieldY + FIELD_HEIGHT)) {
            focus = Focus.NAME;
            return true;
        }
        if (inside(mx, my, searchX, fieldY, searchX + searchWidth, fieldY + FIELD_HEIGHT)) {
            focus = Focus.SEARCH;
            return true;
        }
        if (inside(mx, my, kitsX, kitsTop, kitsX + KITS_WIDTH, kitsBottom)) {
            int index = (int) ((my - kitsTop - 2 + kitScroll) / KIT_ROW);
            if (index >= 0 && index < kits.size()) clickKit(kits.get(index));
            return true;
        }
        for (int b = 0; b < BUTTONS.length; b++) {
            float bx = gridX + b * (buttonWidth + 4);
            if (inside(mx, my, bx, buttonsY, bx + buttonWidth, buttonsY + FIELD_HEIGHT)) {
                clickButton(b);
                return true;
            }
        }
        if (inside(mx, my, paletteX, paletteTop, paletteX + searchWidth, paletteBottom)) {
            int column = (int) ((mx - paletteX - 2) / SLOT);
            int row = (int) ((my - paletteTop - 2 + paletteScroll) / SLOT);
            int index = row * columns + column;
            if (column >= 0 && column < columns && row >= 0 && index < shown.size()) {
                String key = shown.get(index).key();
                if (event.hasShiftDown()) {
                    int empty = Arrays.asList(slots).indexOf("");
                    if (empty >= 0) slots[empty] = key;
                } else {
                    held = key;
                }
            }
            return true;
        }
        held = "";
        return true;
    }

    /** Puts the cursor's item down, trading places with the slot's; shift keeps it on the cursor. */
    private void clickSlot(int slot, boolean shift) {
        if (held.isEmpty()) {
            held = slots[slot];
            slots[slot] = "";
        } else if (shift) {
            slots[slot] = held;
        } else {
            String was = slots[slot];
            slots[slot] = held;
            held = was;
        }
    }

    private void clickKit(String kit) {
        if (kit == null) {
            Arrays.fill(slots, "");
            name = "";
            focus = Focus.NAME;
            say("New kit: place the items and Save", DIM);
        } else {
            open(kit);
        }
    }

    private void clickButton(int button) {
        switch (button) {
            case 0 -> save();
            case 1 -> {
                if (MC.player == null) {
                    say("Join a world to copy your inventory", ERROR);
                    return;
                }
                List<String> keys = KitManager.slots(MC.player.getInventory());
                for (int i = 0; i < KitList.SLOTS; i++) slots[i] = keys.get(i);
                say("Copied your inventory", DIM);
            }
            default -> {
                Arrays.fill(slots, "");
                say("Cleared the slots", DIM);
            }
        }
    }

    private void save() {
        String kit = name.trim();
        if (kit.isEmpty()) {
            focus = Focus.NAME;
            say("Type a kit name first", ERROR);
            return;
        }
        Manager.KIT.save(kit, List.of(slots));
        name = kit;
        say("Saved and loaded " + kit, accent());
        ChatUtil.sendInfo("Saved and loaded kit " + kit);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (mouseX < kitsX + KITS_WIDTH) kitScroll -= (float) vertical * KIT_ROW * 3;
        else paletteScroll -= (float) vertical * SLOT * 3;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        switch (event.key()) {
            case InputConstants.KEY_ESCAPE -> {
                if (!held.isEmpty()) held = "";
                else onClose();
            }
            case InputConstants.KEY_TAB -> focus = focus == Focus.NAME ? Focus.SEARCH : Focus.NAME;
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                if (focus == Focus.NAME) save();
            }
            case InputConstants.KEY_BACKSPACE -> {
                if (focus == Focus.NAME) {
                    if (!name.isEmpty()) name = name.substring(0, name.length() - 1);
                } else if (!query.isEmpty()) {
                    query = query.substring(0, query.length() - 1);
                    paletteScroll = 0;
                }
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
        if (event.codepoint() < 32) return true;
        String typed = Character.toString(event.codepoint());
        if (focus == Focus.NAME) {
            if (name.length() < NAME_LIMIT) name += typed;
        } else {
            query += typed;
            paletteScroll = 0;
        }
        return true;
    }
}

package vanita.client.impl.gui.keybinds;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import vanita.client.EntryPoint;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.categories.client.Keybinds;
import vanita.client.impl.util.keyboard.KeyCodes;
import vanita.client.impl.util.keyboard.Keybinding;
import vanita.client.impl.util.render.Shapes;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Keybind Manager: a keyboard where keys holding binds stand out. Clicking a key (or pressing it) opens a popup
 * listing its modules, each with a remove button and a Toggle/Hold chip, plus Add to bind another module there.
 * Edits go straight to each module's Bind setting, so the ClickGUI shows the same binds.
 */
public class KeybindScreen extends Screen {

    private record Key(int code, String label, String name, float x, float y, float w) {}

    /** A clickable area recorded while drawing; the last one recorded is on top. */
    private record Hit(float x, float y, float x2, float y2, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x2 && my >= y && my < y2;
        }
    }

    private static final float WIDTH_UNITS = 18.5f;
    private static final float HEIGHT_UNITS = 7.5f;
    private static final float MAX_UNIT = 30f;
    private static final List<Key> KEYS = buildKeys();

    private static final int POPUP_WIDTH = 160;
    private static final int PADDING = 6;
    private static final int HEADER = 20;
    private static final int ROW = 24;
    private static final int LIST_ROW = 16;
    private static final int VISIBLE_ROWS = 8;

    private final List<Hit> hits = new ArrayList<>();
    private Key selected;
    private boolean adding;
    private String query = "";
    private int scroll;

    public KeybindScreen() {
        super(Component.literal(EntryPoint.MOD_ID + "-keybinds"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        if (Keybinds.INSTANCE.darken.get()) ctx.fill(0, 0, width, height, 0x78000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        hits.clear();
        Keybinds s = Keybinds.INSTANCE;
        int textColor = s.text.get().getRGB();
        int dimText = mix(s.text.get(), s.background.get(), 0.45f);

        float u = Math.min(MAX_UNIT, Math.min((width - 40) / WIDTH_UNITS, (height - 70) / HEIGHT_UNITS));
        float kbW = u * WIDTH_UNITS;
        float kbH = u * HEIGHT_UNITS;
        float ox = (width - kbW) / 2f;
        float oy = (height - kbH) / 2f + 8;
        float gap = Math.max(1f, u * 0.06f);
        float radius = Math.max(2f, u * 0.14f);

        int fh = Manager.FONT.height();
        round(ctx, ox - 10, oy - 16 - fh, ox + kbW + 10, oy + kbH + 10, 6, s.background.get().getRGB());
        Manager.FONT.draw(ctx, "Keybind Manager", ox, oy - 8 - fh, textColor, false);
        String hint = "Click a key to edit its binds";
        Manager.FONT.draw(ctx, hint, ox + kbW - Manager.FONT.width(hint), oy - 8 - fh, dimText, false);

        for (Key key : KEYS) {
            float x0 = ox + key.x() * u + gap;
            float y0 = oy + key.y() * u + gap;
            float x1 = ox + (key.x() + key.w()) * u - gap;
            float y1 = oy + (key.y() + 1) * u - gap;
            int binds = bound(key.code()).size();
            boolean hover = mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y1;

            Color base = binds > 0 ? s.bound.get() : s.key.get();
            int body = hover ? mix(base, Color.BLACK, 0.08f) : base.getRGB();
            round(ctx, x0, y0 + 0.75f, x1, y1 + 0.75f, radius, 0x30000000);
            if (key == selected) round(ctx, x0 - 1, y0 - 1, x1 + 1, y1 + 1, radius + 1f, s.accent.get().getRGB());
            round(ctx, x0, y0, x1, y1, radius, body);

            drawFitted(ctx, key.label(), (x0 + x1) / 2f, (y0 + y1) / 2f, x1 - x0 - 4, textColor);
            if (binds > 1) {
                String count = String.valueOf(binds);
                float cs = 0.6f;
                ctx.pose().pushMatrix();
                ctx.pose().translate(x1 - 2 - Manager.FONT.width(count) * cs, y0 + 2);
                ctx.pose().scale(cs, cs);
                Manager.FONT.draw(ctx, count, 0, 0, s.accent.get().getRGB(), false);
                ctx.pose().popMatrix();
            }
            hits.add(new Hit(x0, y0, x1, y1, () -> select(key)));
        }

        if (selected != null) {
            // Its own stratum, or the key labels under it would be drawn over it.
            ctx.nextStratum();
            drawPopup(ctx, mouseX, mouseY, ox, oy, u);
        }
    }

    private void drawPopup(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float ox, float oy, float u) {
        Keybinds s = Keybinds.INSTANCE;
        Key key = selected;
        int textColor = s.text.get().getRGB();
        int dimText = mix(s.text.get(), s.popup.get(), 0.5f);
        int fh = Manager.FONT.height();

        List<Module> modules = bound(key.code());
        List<Module> matches = adding ? matches() : List.of();
        int visible = Math.min(VISIBLE_ROWS, matches.size());
        scroll = Math.max(0, Math.min(scroll, matches.size() - visible));
        int bodyHeight = adding
                ? LIST_ROW + 4 + Math.max(1, visible) * LIST_ROW
                : Math.max(1, modules.size()) * (modules.isEmpty() ? LIST_ROW : ROW) + 4 + LIST_ROW;
        int ph = HEADER + bodyHeight + PADDING;

        float keyCx = ox + (key.x() + key.w() / 2f) * u;
        float keyTop = oy + key.y() * u;
        float keyBottom = oy + (key.y() + 1) * u;
        float px = Math.max(4, Math.min(width - POPUP_WIDTH - 4, keyCx - POPUP_WIDTH / 2f));
        boolean below = keyBottom + 6 + ph <= height - 4;
        float py = below ? keyBottom + 6 : keyTop - 6 - ph;
        int pxi = Math.round(px);
        int pyi = Math.round(py);
        int right = pxi + POPUP_WIDTH;

        hits.add(new Hit(pxi, pyi, right, pyi + ph, () -> {}));
        round(ctx, pxi, pyi + 2, right, pyi + ph + 2, 5, 0x38000000);
        round(ctx, pxi, pyi, right, pyi + ph, 5, s.popup.get().getRGB());
        if (below) Shapes.triangle(ctx, keyCx, pyi - 5, 5, 5, true, s.popup.get().getRGB());
        else Shapes.triangle(ctx, keyCx, pyi + ph + 5, 5, 5, false, s.popup.get().getRGB());

        int x = pxi + PADDING;
        int inner = POPUP_WIDTH - PADDING * 2;
        int y = pyi + (HEADER - fh) / 2 + 1;
        Manager.FONT.draw(ctx, adding ? "Add to " + key.name() : key.name() + " Key", x, y, textColor, false);
        if (adding) {
            String back = "Back";
            int bx = right - PADDING - Manager.FONT.width(back);
            boolean hover = mouseX >= bx && mouseX < right - PADDING && mouseY >= pyi && mouseY < pyi + HEADER;
            Manager.FONT.draw(ctx, back, bx, y, hover ? s.accent.get().getRGB() : dimText, false);
            hits.add(new Hit(bx - 2, pyi, right - PADDING + 2, pyi + HEADER, () -> adding = false));
        }
        y = pyi + HEADER;

        if (adding) {
            round(ctx, x, y, x + inner, y + LIST_ROW, 3, mix(s.text.get(), s.popup.get(), 0.92f));
            boolean caret = System.currentTimeMillis() / 500 % 2 == 0;
            String shown = query.isEmpty() ? "Search..." : query + (caret ? "_" : "");
            Manager.FONT.draw(ctx, shown, x + 4, y + (LIST_ROW - fh) / 2f + 1, query.isEmpty() ? dimText : textColor, false);
            y += LIST_ROW + 4;
            if (matches.isEmpty()) {
                Manager.FONT.draw(ctx, "No modules found", x, y + (LIST_ROW - fh) / 2f + 1, dimText, false);
            }
            for (int i = 0; i < visible; i++) {
                Module module = matches.get(scroll + i);
                int ry = y + i * LIST_ROW;
                boolean hover = mouseX >= x && mouseX < x + inner && mouseY >= ry && mouseY < ry + LIST_ROW;
                if (hover) round(ctx, x - 2, ry, x + inner + 2, ry + LIST_ROW, 3, mix(s.accent.get(), s.popup.get(), 0.85f));
                float ty = ry + (LIST_ROW - fh) / 2f + 1;
                Manager.FONT.draw(ctx, module.getName(), x + 2, ty, textColor, false);
                Keybinding current = module.bind.get();
                if (!current.isNone()) {
                    String bind = current.displayName();
                    Manager.FONT.draw(ctx, bind, x + inner - 2 - Manager.FONT.width(bind), ty, dimText, false);
                }
                hits.add(new Hit(x - 2, ry, x + inner + 2, ry + LIST_ROW, () -> {
                    module.bind.bindByUser(Keybinding.ofCode(key.code()));
                    adding = false;
                }));
            }
            return;
        }

        if (modules.isEmpty()) {
            Manager.FONT.draw(ctx, "No modules bound", x, y + (LIST_ROW - fh) / 2f + 1, dimText, false);
            y += LIST_ROW;
        }
        for (Module module : modules) {
            Manager.FONT.draw(ctx, module.getName(), x, y + 3, textColor, false);
            ctx.pose().pushMatrix();
            ctx.pose().translate(x, y + 4 + fh);
            ctx.pose().scale(0.75f, 0.75f);
            Manager.FONT.draw(ctx, module.getCategory().getName(), 0, 0, dimText, false);
            ctx.pose().popMatrix();

            int size = 14;
            int rx = right - PADDING - size;
            int ry = y + (ROW - size) / 2;
            boolean overRemove = mouseX >= rx && mouseX < rx + size && mouseY >= ry && mouseY < ry + size;
            Color removeColor = s.remove.get();
            round(ctx, rx, ry, rx + size, ry + size, 3, overRemove ? mix(removeColor, Color.BLACK, 0.15f) : removeColor.getRGB());
            Manager.FONT.draw(ctx, "x", rx + (size - Manager.FONT.width("x")) / 2f, ry + (size - fh) / 2f, 0xFFFFFFFF, false);
            hits.add(new Hit(rx, ry, rx + size, ry + size, () -> module.bind.bindByUser(Keybinding.none())));

            String mode = module.bindMode.get().name();
            int cw = Manager.FONT.width(mode) + 8;
            int cx = rx - 4 - cw;
            int cy = y + (ROW - 12) / 2;
            boolean overChip = mouseX >= cx && mouseX < cx + cw && mouseY >= cy && mouseY < cy + 12;
            round(ctx, cx, cy, cx + cw, cy + 12, 3, mix(s.accent.get(), s.popup.get(), overChip ? 0.7f : 0.85f));
            Manager.FONT.draw(ctx, mode, cx + 4, cy + (12 - fh) / 2f + 1, s.accent.get().getRGB(), false);
            hits.add(new Hit(cx, cy, cx + cw, cy + 12, () -> module.setBindMode(module.bindMode.get().next())));
            y += ROW;
        }

        y += 4;
        boolean overAdd = mouseX >= x && mouseX < x + inner && mouseY >= y && mouseY < y + LIST_ROW;
        Color accent = s.accent.get();
        round(ctx, x, y, x + inner, y + LIST_ROW, 3, overAdd ? mix(accent, Color.BLACK, 0.12f) : accent.getRGB());
        String add = "+ Add";
        Manager.FONT.draw(ctx, add, x + (inner - Manager.FONT.width(add)) / 2f, y + (LIST_ROW - fh) / 2f + 1, 0xFFFFFFFF, false);
        hits.add(new Hit(x, y, x + inner, y + LIST_ROW, () -> {
            adding = true;
            query = "";
            scroll = 0;
        }));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (hit.contains(event.x(), event.y())) {
                    hit.action().run();
                    return true;
                }
            }
            closePopup();
            return true;
        }
        // Middle and side buttons can be binds too: pressing one opens its key, like a keyboard key.
        int glfwButton = KeyCodes.mouseToGlfw(event.button());
        if (glfwButton >= 2 && !adding) selectCode(Keybinding.ofMouse(glfwButton).code());
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (adding && vertical != 0) scroll -= (int) Math.signum(vertical);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int code = event.key();
        if (adding) {
            switch (code) {
                case InputConstants.KEY_ESCAPE -> adding = false;
                case InputConstants.KEY_BACKSPACE -> {
                    if (!query.isEmpty()) query = query.substring(0, query.length() - 1);
                    scroll = 0;
                }
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    List<Module> matches = matches();
                    if (!matches.isEmpty()) {
                        matches.get(0).bind.bindByUser(Keybinding.ofCode(selected.code()));
                        adding = false;
                    }
                }
                default -> {
                }
            }
            return true;
        }
        if (code == InputConstants.KEY_ESCAPE) {
            if (selected != null) closePopup();
            else onClose();
            return true;
        }
        selectCode(KeyCodes.toGlfw(code));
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
        if (adding && event.codepoint() >= 32) {
            query += Character.toString(event.codepoint());
            scroll = 0;
        }
        return true;
    }

    private void select(Key key) {
        selected = key == selected ? null : key;
        adding = false;
    }

    private void selectCode(int code) {
        for (Key key : KEYS) {
            if (key.code() == code) {
                selected = key;
                adding = false;
                return;
            }
        }
    }

    private void closePopup() {
        selected = null;
        adding = false;
    }

    private static List<Module> bound(int code) {
        List<Module> out = new ArrayList<>();
        for (Module module : Manager.MODULE.getModules()) {
            if (module.bind.getKey() == code) out.add(module);
        }
        return out;
    }

    /** Modules for Add matching the search, minus those already on this key. */
    private List<Module> matches() {
        String q = query.toLowerCase(Locale.ROOT);
        List<Module> out = new ArrayList<>();
        for (Module module : Manager.MODULE.getModules()) {
            if (module.bind.getKey() == selected.code()) continue;
            if (module.getName().toLowerCase(Locale.ROOT).contains(q)) out.add(module);
        }
        out.sort(Comparator.comparing(m -> m.getName().toLowerCase(Locale.ROOT)));
        return out;
    }

    /** Centred on (cx, cy), shrunk to fit {@code maxWidth}. */
    private static void drawFitted(GuiGraphicsExtractor ctx, String text, float cx, float cy, float maxWidth, int color) {
        int w = Manager.FONT.width(text);
        float scale = w > maxWidth ? Math.max(0.4f, maxWidth / w) : 1f;
        ctx.pose().pushMatrix();
        ctx.pose().translate(cx, cy);
        ctx.pose().scale(scale, scale);
        Manager.FONT.draw(ctx, text, -w / 2f, -Manager.FONT.height() / 2f + 1, color, false);
        ctx.pose().popMatrix();
    }

    private static void round(GuiGraphicsExtractor ctx, float x, float y, float x2, float y2, float radius, int color) {
        Shapes.rounded(ctx, x, y, x2, y2, radius, color);
    }

    /** {@code a} moved {@code t} of the way to {@code b}, keeping {@code a}'s alpha. */
    private static int mix(Color a, Color b, float t) {
        int r = Math.round(a.getRed() + (b.getRed() - a.getRed()) * t);
        int g = Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int bl = Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t);
        return new Color(r, g, bl, a.getAlpha()).getRGB();
    }

    /** SDL_SCANCODE_APPLICATION, the Menu key: InputConstants has no name for it. */
    private static final int SDL_APPLICATION = 101;

    /**
     * The layout holds stored bind codes, which are GLFW: named keys are converted from their SDL scancode; GLFW
     * numbers digits and letters by their ASCII character.
     */
    private static int glfw(int sdlKey) {
        return KeyCodes.toGlfw(sdlKey);
    }

    private static List<Key> buildKeys() {
        List<Key> keys = new ArrayList<>();
        Row row = new Row(keys, 0);
        row.key(glfw(InputConstants.KEY_ESCAPE), "Esc", "Escape", 1).gap(1);
        for (int i = 0; i < 12; i++) {
            if (i == 4 || i == 8) row.gap(0.5f);
            row.key(glfw(InputConstants.KEY_F1 + i), "F" + (i + 1), 1);
        }
        row.at(15.5f).key(glfw(InputConstants.KEY_PRINTSCREEN), "PrtSc", "Print Screen", 1)
                .key(glfw(InputConstants.KEY_SCROLLLOCK), "ScrLk", "Scroll Lock", 1)
                .key(glfw(InputConstants.KEY_PAUSE), "Pause", 1);

        row = new Row(keys, 1.25f);
        row.key(glfw(InputConstants.KEY_GRAVE), "`", 1);
        for (int i = 1; i <= 10; i++) row.key('0' + i % 10, String.valueOf(i % 10), 1);
        row.key(glfw(InputConstants.KEY_MINUS), "-", 1).key(glfw(InputConstants.KEY_EQUALS), "=", 1)
                .key(glfw(InputConstants.KEY_BACKSPACE), "Backspace", 2);
        row.at(15.5f).key(glfw(InputConstants.KEY_INSERT), "Ins", "Insert", 1).key(glfw(InputConstants.KEY_HOME), "Home", 1)
                .key(glfw(InputConstants.KEY_PAGEUP), "PgUp", "Page Up", 1);

        row = new Row(keys, 2.25f);
        row.key(glfw(InputConstants.KEY_TAB), "Tab", 1.5f).letters("QWERTYUIOP")
                .key(glfw(InputConstants.KEY_LBRACKET), "[", 1).key(glfw(InputConstants.KEY_RBRACKET), "]", 1)
                .key(glfw(InputConstants.KEY_BACKSLASH), "\\", 1.5f);
        row.at(15.5f).key(glfw(InputConstants.KEY_DELETE), "Del", "Delete", 1).key(glfw(InputConstants.KEY_END), "End", 1)
                .key(glfw(InputConstants.KEY_PAGEDOWN), "PgDn", "Page Down", 1);

        row = new Row(keys, 3.25f);
        row.key(glfw(InputConstants.KEY_CAPSLOCK), "Caps", "Caps Lock", 1.75f).letters("ASDFGHJKL")
                .key(glfw(InputConstants.KEY_SEMICOLON), ";", 1).key(glfw(InputConstants.KEY_APOSTROPHE), "'", 1)
                .key(glfw(InputConstants.KEY_RETURN), "Enter", 2.25f);

        row = new Row(keys, 4.25f);
        row.key(glfw(InputConstants.KEY_LSHIFT), "Shift", "Left Shift", 2.25f).letters("ZXCVBNM")
                .key(glfw(InputConstants.KEY_COMMA), ",", 1).key(glfw(InputConstants.KEY_PERIOD), ".", 1).key(glfw(InputConstants.KEY_SLASH), "/", 1)
                .key(glfw(InputConstants.KEY_RSHIFT), "Shift", "Right Shift", 2.75f);
        row.at(16.5f).key(glfw(InputConstants.KEY_UP), "Up", "Arrow Up", 1);

        row = new Row(keys, 5.25f);
        row.key(glfw(InputConstants.KEY_LCONTROL), "Ctrl", "Left Ctrl", 1.25f)
                .key(glfw(InputConstants.KEY_LGUI), "Win", "Left Win", 1.25f)
                .key(glfw(InputConstants.KEY_LALT), "Alt", "Left Alt", 1.25f)
                .key(glfw(InputConstants.KEY_SPACE), "Space", 6.25f)
                .key(glfw(InputConstants.KEY_RALT), "Alt", "Right Alt", 1.25f)
                .key(glfw(InputConstants.KEY_RGUI), "Win", "Right Win", 1.25f)
                .key(glfw(SDL_APPLICATION), "Menu", 1.25f)
                .key(glfw(InputConstants.KEY_RCONTROL), "Ctrl", "Right Ctrl", 1.25f);
        row.at(15.5f).key(glfw(InputConstants.KEY_LEFT), "Left", "Arrow Left", 1).key(glfw(InputConstants.KEY_DOWN), "Down", "Arrow Down", 1)
                .key(glfw(InputConstants.KEY_RIGHT), "Right", "Arrow Right", 1);

        row = new Row(keys, 6.5f);
        for (int button = 2; button <= 4; button++) {
            row.key(Keybinding.ofMouse(button).code(), "Mouse " + (button + 1), 2);
        }
        return List.copyOf(keys);
    }

    /** Lays keys left to right in key units. */
    private static final class Row {
        private final List<Key> out;
        private final float y;
        private float x;

        Row(List<Key> out, float y) {
            this.out = out;
            this.y = y;
        }

        Row key(int code, String label, float w) {
            return key(code, label, label, w);
        }

        Row key(int code, String label, String name, float w) {
            out.add(new Key(code, label, name, x, y, w));
            x += w;
            return this;
        }

        Row letters(String letters) {
            for (char c : letters.toCharArray()) key(c, String.valueOf(c), 1);
            return this;
        }

        Row gap(float w) {
            x += w;
            return this;
        }

        Row at(float x) {
            this.x = x;
            return this;
        }
    }
}

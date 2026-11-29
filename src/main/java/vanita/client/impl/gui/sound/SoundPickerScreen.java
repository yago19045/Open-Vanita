package vanita.client.impl.gui.sound;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.EntryPoint;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.Sounds;
import vanita.client.impl.setting.settings.SoundSetting;
import vanita.client.impl.util.render.Shapes;
import vanita.client.impl.util.sound.ClientSound;
import vanita.client.impl.util.sound.SoundBank;
import vanita.client.impl.util.sound.SoundPack;
import vanita.client.impl.util.sound.SoundPlayer;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Picks a sound of the sound folder: the packs on the left, the chosen pack's sounds on the right. A click on a sound
 * plays it and, for a setting, picks it; the search looks through every pack. Opened by Browse it only plays.
 */
public class SoundPickerScreen extends Screen {

    private static final int PAD = 8;
    private static final int ROW = 14;
    private static final int SEARCH = 16;
    private static final int COLUMN_HEADER = 14;

    private static final int PANEL = 0xF0141418;
    private static final int COLUMN = 0xFF1D1D23;
    private static final int FIELD = 0xFF26262E;
    private static final int HOVER = 0x22FFFFFF;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int DIM = 0xFF9A9AA6;

    /** Null when browsing. */
    private final SoundSetting setting;
    private final Screen parent;

    private SoundPack pack;
    private String query = "";
    private float leftScroll;
    private float rightScroll;
    /** Hover sound: the row under the cursor last frame, as column * 1_000_000 + index; -1 for none. */
    private int hoveredRow = -1;
    private int hoverThisFrame = -1;

    // Layout and lists of the last frame, for clicks and scrolling.
    private float leftX, rightX, leftWidth, rightWidth, listTop, listBottom;
    private float noneX, noneY, noneX2, noneY2;
    private List<SoundPack> packs = List.of();
    private List<ClientSound> sounds = List.of();

    public SoundPickerScreen(SoundSetting setting, Screen parent) {
        super(Component.literal(EntryPoint.MOD_ID + "-sounds"));
        this.setting = setting;
        this.parent = parent;
        List<SoundPack> all = SoundBank.getPacks();
        ClientSound picked = setting == null ? null : setting.getSound();
        for (SoundPack p : all) {
            if (picked != null && p.name().equals(picked.getPack())) pack = p;
        }
        if (pack == null && !all.isEmpty()) pack = all.get(0);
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

        String title = setting == null ? "Sounds" : (setting.getModule() != null ? setting.getModule().getName() + " - " : "")
                + setting.getPath();
        Manager.FONT.draw(ctx, title, x0 + PAD, y0 + PAD, TEXT, false);
        String hint = setting == null ? "Click to listen  |  Esc to go back" : "Click to pick  |  Esc to go back";
        Manager.FONT.draw(ctx, hint, x0 + pw - PAD - Manager.FONT.width(hint), y0 + PAD, DIM, false);

        float sy = y0 + PAD + fh + 6;
        Shapes.rounded(ctx, x0 + PAD, sy, x0 + pw - PAD, sy + SEARCH, 3, FIELD);
        boolean caret = System.currentTimeMillis() / 500 % 2 == 0;
        String shown = query.isEmpty() ? "Search sounds..." : query + (caret ? "_" : "");
        Manager.FONT.draw(ctx, shown, x0 + PAD + 4, sy + (SEARCH - fh) / 2f + 1, query.isEmpty() ? DIM : TEXT, false);

        packs = SoundBank.getPacks();
        String q = query.toLowerCase(Locale.ROOT);
        List<ClientSound> list = new ArrayList<>();
        if (q.isEmpty()) {
            if (pack != null) list.addAll(pack.sounds());
        } else {
            for (SoundPack p : packs) {
                for (ClientSound s : p.sounds()) if (s.getId().toLowerCase(Locale.ROOT).contains(q)) list.add(s);
            }
        }
        sounds = list;

        leftWidth = Math.max(90, (pw - PAD * 3) * 0.32f);
        rightWidth = pw - PAD * 3 - leftWidth;
        leftX = x0 + PAD;
        rightX = leftX + leftWidth + PAD;
        float headerY = sy + SEARCH + 8;
        listTop = headerY + COLUMN_HEADER;
        listBottom = y0 + ph - PAD;

        Manager.FONT.draw(ctx, "Packs (" + packs.size() + ")", leftX, headerY, DIM, false);
        String right = q.isEmpty() ? (pack == null ? "Sounds" : pack.name()) + " (" + list.size() + ")" : "Found (" + list.size() + ")";
        Manager.FONT.draw(ctx, right, rightX, headerY, DIM, false);
        noneX = noneX2 = noneY = noneY2 = 0;
        if (setting != null) {
            String none = "None";
            noneX = rightX + rightWidth - Manager.FONT.width(none);
            noneY = headerY - 2;
            noneX2 = rightX + rightWidth;
            noneY2 = headerY + fh;
            boolean over = mouseX >= noneX && mouseX < noneX2 && mouseY >= noneY && mouseY < noneY2;
            Manager.FONT.draw(ctx, none, noneX, headerY, over || setting.get().isEmpty() ? accent() : DIM, false);
        }

        hoverThisFrame = -1;
        List<String> packNames = new ArrayList<>();
        for (SoundPack p : packs) packNames.add(p.name());
        leftScroll = drawColumn(ctx, packNames, leftX, leftWidth, leftScroll, mouseX, mouseY,
                pack == null ? -1 : packs.indexOf(pack), "No packs in " + SoundBank.directory().getFileName());
        List<String> soundNames = new ArrayList<>();
        int selected = -1;
        for (int i = 0; i < list.size(); i++) {
            ClientSound s = list.get(i);
            soundNames.add(q.isEmpty() ? s.getName() : s.getId());
            if (setting != null && s.getId().equals(setting.get())) selected = i;
        }
        rightScroll = drawColumn(ctx, soundNames, rightX, rightWidth, rightScroll, mouseX, mouseY, selected, "Nothing found");
        if (hoverThisFrame != -1 && hoverThisFrame != hoveredRow) Sounds.trigger(Sounds.Event.HOVER);
        hoveredRow = hoverThisFrame;
    }

    /** Draws one list and returns its scroll, clamped to what the list can scroll. */
    private float drawColumn(GuiGraphicsExtractor ctx, List<String> list, float x, float w, float scroll, int mouseX, int mouseY,
                             int selected, String empty) {
        float height = listBottom - listTop;
        float max = Math.max(0, list.size() * ROW - height);
        scroll = Math.max(0, Math.min(scroll, max));
        Shapes.rounded(ctx, x, listTop, x + w, listBottom, 4, COLUMN);
        int fh = Manager.FONT.height();
        if (list.isEmpty()) {
            Manager.FONT.draw(ctx, empty, x + 6, listTop + 6, DIM, false);
            return scroll;
        }
        ctx.enableScissor(Math.round(x), Math.round(listTop), Math.round(x + w), Math.round(listBottom));
        int first = (int) (scroll / ROW);
        int last = Math.min(list.size(), (int) Math.ceil((scroll + height) / ROW));
        boolean inColumn = mouseX >= x && mouseX < x + w && mouseY >= listTop && mouseY < listBottom;
        int accent = accent();
        for (int i = first; i < last; i++) {
            float ry = listTop + i * ROW - scroll;
            if (inColumn && mouseY >= ry && mouseY < ry + ROW) hoverThisFrame = (x == leftX ? 0 : 1_000_000) + i;
            if (inColumn && mouseY >= ry && mouseY < ry + ROW) ctx.fill(Math.round(x), Math.round(ry), Math.round(x + w), Math.round(ry + ROW), HOVER);
            Manager.FONT.draw(ctx, list.get(i), x + 6, ry + (ROW - fh) / 2f + 1, i == selected ? accent : TEXT, false);
        }
        ctx.disableScissor();
        if (max > 0) {
            float barHeight = Math.max(12, height * height / (list.size() * ROW));
            float barY = listTop + (height - barHeight) * (scroll / max);
            Shapes.rounded(ctx, x + w - 4, barY + 1, x + w - 1.5f, barY + barHeight - 1, 1.25f, 0x60FFFFFF);
        }
        return scroll;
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
        if (setting != null && mx >= noneX && mx < noneX2 && my >= noneY && my < noneY2) {
            setting.set("");
            return true;
        }
        if (my < listTop || my >= listBottom) return true;
        if (mx >= leftX && mx < leftX + leftWidth) {
            int index = (int) ((my - listTop + leftScroll) / ROW);
            if (index >= 0 && index < packs.size()) {
                pack = packs.get(index);
                query = "";
                rightScroll = 0;
            }
        } else if (mx >= rightX && mx < rightX + rightWidth) {
            int index = (int) ((my - listTop + rightScroll) / ROW);
            if (index >= 0 && index < sounds.size()) {
                ClientSound sound = sounds.get(index);
                if (setting != null) setting.set(sound.getId());
                SoundPlayer.play(sound, previewVolume(), true);
            }
        }
        return true;
    }

    /** The preview plays at the volume of the event it is picked for, when that is known. */
    private float previewVolume() {
        Sounds sounds = Sounds.INSTANCE;
        return setting == null || sounds == null ? 1f : sounds.volumeOf(setting);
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
                rightScroll = 0;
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
            rightScroll = 0;
        }
        return true;
    }
}

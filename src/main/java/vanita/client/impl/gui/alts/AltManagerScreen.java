package vanita.client.impl.gui.alts;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import vanita.client.impl.gui.splash.TitleScreenStyle;
import vanita.client.impl.gui.splash.VanitaMenus;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.alts.Alt;
import vanita.client.impl.management.alts.MicrosoftAuth;
import vanita.client.impl.util.render.Shapes;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * The alt manager, in the title screen's night: a glass panel with the accounts, the one in use in green. A double
 * click, or a click and Enter, logs in; Offline asks for the name in a small dialog; Microsoft runs the device-code
 * sign-in inside the panel. Network work runs on its own threads; the screen reads their state in {@link #tick()}.
 */
public class AltManagerScreen extends Screen {
    private static final int OK = 0xFF78DC96;
    private static final int BAD = 0xFFEB6E6E;
    private static final int DIM = 0xFF8C98BE;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int CODE = 0xFFFFE070;

    private static final int PANEL_HALF = 160;
    private static final int PANEL_TOP = 44;
    private static final int ROW = 26, GAP = 3, PAD = 6;
    private static final int MOON = 22, MOON_Y = 21;
    private static final int POPUP_W = 220, POPUP_H = 92;

    private static final int PANEL_FILL = 0xB8060B1E, PANEL_EDGE = 0xFF1C2D66;
    private static final int ROW_FILL = 0x2A101C44, ROW_HOVER = 0x46182C6A, ROW_SELECTED = 0x74203A88;
    private static final int EDGE_HOVER = 0xFF2A4596, EDGE_SELECTED = 0xFF5A86FF, EDGE_CURRENT = 0xFF3FBF6A;
    private static final int BADGE_MICROSOFT = 0xFF2B4FB8, BADGE_OFFLINE = 0xFF3A4566, BADGE_CURRENT = 0xFF2E9E5A;

    private final Screen parent;
    private final List<Alt> alts = new ArrayList<>();
    private Alt selected;
    private float scroll;

    private Button login, offline, microsoft, delete, restore, back;
    private Button copyCode, openLink, cancel;

    private boolean popupOpen;
    private EditBox nameBox;
    private Button popupAdd, popupCancel;
    private String popupError = "";

    private MicrosoftAuth.Login signIn;
    /** A refresh is running on another thread; buttons stay locked until it reports back. */
    private volatile boolean busy;
    private String status = "";
    private int statusColor = DIM;

    public AltManagerScreen(Screen parent) {
        super(Component.literal("Alt Manager"));
        this.parent = parent;
    }

    // Layout -------------------------------------------------------------------------------------------------------

    private int panelX0() { return width / 2 - PANEL_HALF; }
    private int panelX1() { return width / 2 + PANEL_HALF; }
    private int panelY1() { return Math.max(PANEL_TOP + 60, height - 72); }
    private int listX0() { return panelX0() + PAD; }
    private int listX1() { return panelX1() - PAD; }
    private int listY0() { return PANEL_TOP + PAD; }
    private int listY1() { return panelY1() - PAD; }
    private int popupX() { return (width - POPUP_W) / 2; }
    private int popupY() { return (height - POPUP_H) / 2; }

    /** The header: the moon, then the title over who is playing, centred as one block. Returns the moon's centre x. */
    private int headerMoonX() {
        int text = Math.max(menuFont().width(title.getString()), menuFont().width("Playing as " + Manager.ALT.currentName()));
        int block = MOON + 8 + text;
        return width / 2 - block / 2 + MOON / 2;
    }

    /** Measures with the font the text is drawn in: the Font module's when it is on. */
    private Font menuFont() {
        return VanitaMenus.font(font);
    }

    @Override
    protected void init() {
        int cx = width / 2;
        int row1 = height - 52, row2 = height - 28;
        login = addRenderableWidget(Button.builder(Component.literal("Login"), b -> loginSelected()).bounds(cx - 154, row1, 100, 20).build());
        offline = addRenderableWidget(Button.builder(Component.literal("Offline"), b -> openPopup()).bounds(cx - 50, row1, 100, 20).build());
        microsoft = addRenderableWidget(Button.builder(Component.literal("Microsoft"), b -> startMicrosoft()).bounds(cx + 54, row1, 100, 20).build());
        delete = addRenderableWidget(Button.builder(Component.literal("Delete"), b -> deleteSelected()).bounds(cx - 154, row2, 100, 20).build());
        restore = addRenderableWidget(Button.builder(Component.literal("Restore"), b -> restore()).bounds(cx - 50, row2, 100, 20).build());
        back = addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose()).bounds(cx + 54, row2, 100, 20).build());

        int panelY = (listY0() + listY1()) / 2 + 20;
        copyCode = addRenderableWidget(Button.builder(Component.literal("Copy code"), b -> copyCode()).bounds(cx - 154, panelY, 100, 20).build());
        openLink = addRenderableWidget(Button.builder(Component.literal("Open link"), b -> openLink()).bounds(cx - 50, panelY, 100, 20).build());
        cancel = addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> cancelSignIn()).bounds(cx + 54, panelY, 100, 20).build());

        // The dialog's widgets take input but are drawn by hand, above a dimmed screen.
        String typed = nameBox == null ? "" : nameBox.getValue();
        int px = popupX(), py = popupY();
        nameBox = addWidget(new EditBox(font, px + 16, py + 34, POPUP_W - 32, 12, Component.literal("Username")));
        nameBox.setBordered(false);
        nameBox.setMaxLength(16);
        nameBox.setHint(Component.literal("Username"));
        nameBox.setTextColor(WHITE);
        nameBox.setValue(typed);
        popupAdd = addWidget(Button.builder(Component.literal("Add"), b -> confirmOffline()).bounds(px + 10, py + POPUP_H - 30, 96, 20).build());
        popupCancel = addWidget(Button.builder(Component.literal("Cancel"), b -> closePopup()).bounds(px + POPUP_W - 106, py + POPUP_H - 30, 96, 20).build());
        if (popupOpen) setFocused(nameBox);

        refill();
        // Only when nothing else is shown, so a resize does not wipe a newer message.
        if (Manager.ALT.loadFailed() && status.isEmpty()) {
            report("alts.json could not be read; changes will not be saved.", false);
        }
        updateButtons();
    }

    private void refill() {
        alts.clear();
        alts.addAll(Manager.ALT.all());
        if (selected != null && !alts.contains(selected)) selected = null;
        clampScroll();
    }

    @Override
    public void tick() {
        if (signIn != null && !signIn.running()) {
            MicrosoftAuth.Stage stage = signIn.stage();
            if (stage == MicrosoftAuth.Stage.DONE && signIn.result() != null) {
                Manager.ALT.upsert(signIn.result());
                refill();
                select(signIn.result());
                report("Added " + signIn.result().getName() + ".", true);
            } else if (stage == MicrosoftAuth.Stage.FAILED || stage == MicrosoftAuth.Stage.CANCELLED) {
                report(signIn.message(), false);
            }
            signIn = null;
        }
        updateButtons();
    }

    private boolean signingIn() {
        return signIn != null && signIn.running();
    }

    private void updateButtons() {
        boolean panel = signingIn();
        boolean idle = !busy && !panel && !popupOpen;
        boolean inWorld = minecraft.level != null;
        login.active = idle && !inWorld && selected != null;
        offline.active = idle;
        microsoft.active = idle;
        delete.active = idle && selected != null;
        restore.active = idle && !inWorld && Manager.ALT.switched();
        back.active = !popupOpen;
        boolean waiting = panel && signIn.stage() == MicrosoftAuth.Stage.WAITING;
        copyCode.visible = openLink.visible = waiting;
        cancel.visible = panel;
        nameBox.visible = popupAdd.visible = popupCancel.visible = popupOpen;
    }

    // Actions ------------------------------------------------------------------------------------------------------

    private void loginSelected() {
        // Two clicks in one tick land before tick() disables the button.
        if (busy || signingIn() || popupOpen || selected == null) return;
        if (minecraft.level != null) {
            report("Leave the world to switch accounts.", false);
            return;
        }
        Alt alt = selected;
        if (Manager.ALT.isCurrent(alt)) {
            report("Already playing as " + alt.getName() + ".", true);
            return;
        }
        if (!alt.needsRefresh()) switchTo(alt);
        else startRefresh(alt);
        updateButtons();
    }

    private void startRefresh(Alt alt) {
        busy = true;
        report("Refreshing " + alt.getName() + "...", true);
        Thread thread = new Thread(() -> {
            MicrosoftAuth.RefreshResult result = null;
            try {
                result = MicrosoftAuth.refresh(alt);
            } finally {
                // Even an Error hands back to the client thread, so busy can never stay stuck.
                MicrosoftAuth.RefreshResult outcome = result;
                Minecraft.getInstance().execute(() -> finishRefresh(alt, outcome));
            }
        }, "Vanita Alt Refresh");
        thread.setDaemon(true);
        thread.start();
    }

    /** Client thread. {@code result} is null when the refresh threw. */
    private void finishRefresh(Alt alt, MicrosoftAuth.RefreshResult result) {
        busy = false;
        if (result == null) {
            report("Refresh failed.", false);
            return;
        }
        if (result.status() != MicrosoftAuth.RefreshResult.Status.OK) {
            report(result.message(), false);
            return;
        }
        Manager.ALT.save();
        // Back/Esc stay active while busy: once this screen is gone (maybe joining a server, level still null) the
        // session must not change under the connection. The fresh token is kept, so the next Login switches at once.
        if (minecraft.gui.screen() == this) switchTo(alt);
    }

    private void switchTo(Alt alt) {
        boolean ok = Manager.ALT.apply(alt);
        report(ok ? "Now playing as " + alt.getName() + "." : "Could not switch the session.", ok);
    }

    private void openPopup() {
        if (busy || signingIn()) return;
        popupOpen = true;
        popupError = "";
        nameBox.setValue("");
        setFocused(nameBox);
        updateButtons();
    }

    private void closePopup() {
        popupOpen = false;
        setFocused(null);
        updateButtons();
    }

    private void confirmOffline() {
        String name = nameBox.getValue().trim();
        if (!Alt.validName(name)) {
            popupError = "3 to 16 letters, numbers or _";
            return;
        }
        if (!Manager.ALT.addOffline(name)) {
            popupError = name + " is already on the list.";
            return;
        }
        closePopup();
        refill();
        for (Alt alt : alts) if (alt.getType() == Alt.Type.OFFLINE && alt.getName().equals(name)) select(alt);
        report("Added " + name + ".", true);
    }

    private void startMicrosoft() {
        // Two clicks in one tick would start two sign-ins and orphan the first.
        if (busy || signingIn() || popupOpen) return;
        signIn = MicrosoftAuth.startDeviceLogin();
        report("", true);
        updateButtons();
    }

    private void deleteSelected() {
        if (selected == null) return;
        Alt alt = selected;
        int index = alts.indexOf(alt);
        Manager.ALT.remove(alt);
        refill();
        selected = alts.isEmpty() ? null : alts.get(Math.min(index, alts.size() - 1));
        report("Removed " + alt.getName() + ".", true);
    }

    private void restore() {
        boolean ok = Manager.ALT.restoreOriginal();
        report(ok ? "Back on " + Manager.ALT.currentName() + "." : "Nothing to restore.", ok);
    }

    private void copyCode() {
        if (signIn == null) return;
        minecraft.keyboardHandler.setClipboard(signIn.userCode());
        report("Code copied.", true);
    }

    /** The link comes from Microsoft's reply: only an https link is handed to the OS. */
    private void openLink() {
        if (signIn == null) return;
        String uri = signIn.verificationUri();
        if (uri != null && uri.startsWith("https://")) {
            try {
                Blaze3D.openUri(URI.create(uri));
            } catch (IllegalArgumentException ignored) {
                // a malformed link is not opened, as the old Util.OS.openUri did (it only logged)
            }
        } else {
            report("The sign-in link is not https; not opening it.", false);
        }
    }

    private void cancelSignIn() {
        if (signIn != null) signIn.cancel();
    }

    private void report(String message, boolean good) {
        status = message;
        statusColor = good ? OK : BAD;
    }

    // The list -----------------------------------------------------------------------------------------------------

    private int contentHeight() {
        return alts.isEmpty() ? 0 : alts.size() * (ROW + GAP) - GAP;
    }

    private void clampScroll() {
        float max = Math.max(0, contentHeight() - (listY1() - listY0()));
        scroll = Math.max(0, Math.min(max, scroll));
    }

    private void select(Alt alt) {
        selected = alt;
        int index = alts.indexOf(alt);
        if (index < 0) return;
        // Scroll just enough to show it.
        int top = index * (ROW + GAP), view = listY1() - listY0();
        if (top < scroll) scroll = top;
        else if (top + ROW > scroll + view) scroll = top + ROW - view;
        clampScroll();
    }

    /** The account under the point, or null (gaps between rows included). */
    private Alt altAt(double x, double y) {
        if (x < listX0() || x >= listX1() || y < listY0() || y >= listY1()) return null;
        double inList = y - listY0() + scroll;
        int index = (int) (inList / (ROW + GAP));
        if (index < 0 || index >= alts.size() || inList - index * (ROW + GAP) >= ROW) return null;
        return alts.get(index);
    }

    private boolean listShown() {
        return !signingIn();
    }

    // Input --------------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (popupOpen) {
            int px = popupX(), py = popupY();
            boolean inside = event.x() >= px && event.x() < px + POPUP_W && event.y() >= py && event.y() < py + POPUP_H;
            if (!inside) {
                closePopup();
                return true;
            }
            for (AbstractWidget widget : List.<AbstractWidget>of(nameBox, popupAdd, popupCancel)) {
                if (widget.mouseClicked(event, doubleClick)) {
                    if (widget == nameBox) setFocused(nameBox);
                    return true;
                }
            }
            setFocused(nameBox);
            return true;
        }
        if (listShown() && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            Alt alt = altAt(event.x(), event.y());
            if (alt != null) {
                boolean again = alt == selected;
                select(alt);
                setFocused(null);
                if (doubleClick && again) loginSelected();
                updateButtons();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (!popupOpen && listShown() && vertical != 0) {
            scroll -= (float) vertical * (ROW + GAP);
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        boolean enter = key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER;
        if (popupOpen) {
            if (enter) {
                confirmOffline();
                return true;
            }
            if (key == InputConstants.KEY_ESCAPE) {
                closePopup();
                return true;
            }
            nameBox.keyPressed(event);
            return true;
        }
        if (listShown() && enter && selected != null) {
            loginSelected();
            return true;
        }
        if (listShown() && !alts.isEmpty() && (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)) {
            int index = selected == null ? -1 : alts.indexOf(selected);
            index = key == InputConstants.KEY_UP ? Math.max(0, index - 1) : Math.min(alts.size() - 1, index + 1);
            select(alts.get(index));
            updateButtons();
            return true;
        }
        return super.keyPressed(event);
    }

    // Drawing ------------------------------------------------------------------------------------------------------

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        TitleScreenStyle.backdrop(graphics, width, height, headerMoonX(), MOON_Y, MOON / 2f);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        int mx = popupOpen ? -1 : mouseX, my = popupOpen ? -1 : mouseY;
        drawHeader(graphics);
        Shapes.rounded(graphics, panelX0(), PANEL_TOP, panelX1(), panelY1(), 6, PANEL_FILL);
        Shapes.roundedOutline(graphics, panelX0(), PANEL_TOP, panelX1(), panelY1(), 6, PANEL_EDGE);

        if (signingIn()) drawSignIn(graphics);
        else drawList(graphics, mx, my);

        if (!status.isEmpty()) graphics.centeredText(font, status, width / 2, panelY1() + 6, statusColor);

        super.extractRenderState(graphics, mx, my, a);

        if (popupOpen) drawPopup(graphics, mouseX, mouseY, a);
    }

    private void drawHeader(GuiGraphicsExtractor graphics) {
        int moonX = headerMoonX();
        TitleScreenStyle.moonAt(graphics, moonX, MOON_Y, MOON, 1f);
        int x = moonX + MOON / 2 + 8;
        graphics.text(font, title.getString(), x, MOON_Y - 10, WHITE);
        String prefix = "Playing as ";
        graphics.text(font, prefix, x, MOON_Y + 3, DIM);
        graphics.text(font, Manager.ALT.currentName(), x + menuFont().width(prefix), MOON_Y + 3, OK);
    }

    private void drawList(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x0 = listX0(), x1 = listX1(), y0 = listY0(), y1 = listY1();
        if (alts.isEmpty()) {
            int cy = (y0 + y1) / 2;
            graphics.centeredText(font, "No accounts yet", width / 2, cy - 10, WHITE);
            graphics.centeredText(font, "Add one with Offline or Microsoft below.", width / 2, cy + 2, DIM);
            return;
        }
        boolean overflow = contentHeight() > y1 - y0;
        int rowX1 = overflow ? x1 - 6 : x1;
        Alt hovered = altAt(mouseX, mouseY);

        graphics.enableScissor(x0, y0, x1, y1);
        for (int i = 0; i < alts.size(); i++) {
            int y = Math.round(y0 + i * (ROW + GAP) - scroll);
            if (y + ROW < y0 || y > y1) continue;
            drawRow(graphics, alts.get(i), x0, y, rowX1, alts.get(i) == hovered);
        }
        graphics.disableScissor();

        if (overflow) {
            float view = y1 - y0, content = contentHeight();
            float barH = Math.max(16, view * view / content);
            float barY = y0 + (view - barH) * (scroll / (content - view));
            Shapes.rounded(graphics, x1 - 3, y0, x1, y1, 1.5f, 0x30223A80);
            Shapes.rounded(graphics, x1 - 3, barY, x1, barY + barH, 1.5f, 0xC05A86FF);
        }
    }

    private void drawRow(GuiGraphicsExtractor graphics, Alt alt, int x0, int y, int x1, boolean hovered) {
        boolean current = Manager.ALT.isCurrent(alt);
        boolean chosen = alt == selected;
        Shapes.rounded(graphics, x0, y, x1, y + ROW, 4, chosen ? ROW_SELECTED : hovered ? ROW_HOVER : ROW_FILL);
        int edge = current ? EDGE_CURRENT : chosen ? EDGE_SELECTED : hovered ? EDGE_HOVER : 0;
        if (edge != 0) Shapes.roundedOutline(graphics, x0, y, x1, y + ROW, 4, edge);

        // A badge with the first letter, green for the account in use.
        int bx = x0 + 5, by = y + 5, bs = ROW - 10;
        int badge = current ? BADGE_CURRENT : alt.getType() == Alt.Type.MICROSOFT ? BADGE_MICROSOFT : BADGE_OFFLINE;
        Shapes.rounded(graphics, bx, by, bx + bs, by + bs, 3, badge);
        String initial = alt.getName().isEmpty() ? "?" : alt.getName().substring(0, 1).toUpperCase();
        graphics.centeredText(font, initial, bx + bs / 2, by + (bs - 8) / 2, WHITE);

        int tx = bx + bs + 7;
        graphics.text(font, alt.getName(), tx, y + 4, current ? OK : WHITE);
        String kind;
        int kindColor = DIM;
        if (alt.getType() == Alt.Type.OFFLINE) {
            kind = "Offline";
        } else if (alt.needsLogin()) {
            kind = "Microsoft · sign in again";
            kindColor = BAD;
        } else {
            kind = "Microsoft";
        }
        graphics.text(font, kind, tx, y + 15, kindColor);

        if (current) {
            String label = "Logged in";
            int lx = x1 - 6 - menuFont().width(label);
            graphics.text(font, label, lx, y + (ROW - 8) / 2, OK);
            Shapes.disc(graphics, lx - 6, y + ROW / 2f, 2.5f, OK);
        }
    }

    private void drawSignIn(GuiGraphicsExtractor graphics) {
        int y = (listY0() + listY1()) / 2 - 40;
        graphics.centeredText(font, "Microsoft sign-in", width / 2, y - 16, WHITE);
        if (signIn.stage() == MicrosoftAuth.Stage.WAITING) {
            graphics.centeredText(font, "Go to " + signIn.verificationUri() + " and enter:", width / 2, y, DIM);
            graphics.centeredText(font, signIn.userCode(), width / 2, y + 16, CODE);
            graphics.centeredText(font, signIn.message(), width / 2, y + 32, DIM);
        } else {
            graphics.centeredText(font, signIn.message(), width / 2, y + 16, WHITE);
        }
    }

    private void drawPopup(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        // Its own stratum, or the buttons' labels under it would be drawn over it.
        graphics.nextStratum();
        graphics.fill(0, 0, width, height, 0x90020410);
        int px = popupX(), py = popupY();
        Shapes.rounded(graphics, px, py, px + POPUP_W, py + POPUP_H, 6, 0xF0081130);
        Shapes.roundedOutline(graphics, px, py, px + POPUP_W, py + POPUP_H, 6, 0xFF2A4596);
        graphics.centeredText(font, "Offline account", width / 2, py + 10, WHITE);

        int fx0 = px + 10, fy0 = py + 28, fx1 = px + POPUP_W - 10, fy1 = fy0 + 20;
        Shapes.rounded(graphics, fx0, fy0, fx1, fy1, 4, 0xE0040817);
        Shapes.roundedOutline(graphics, fx0, fy0, fx1, fy1, 4, nameBox.isFocused() ? 0xFF6F98FF : 0xFF22397E);
        nameBox.extractRenderState(graphics, mouseX, mouseY, a);
        if (!popupError.isEmpty()) graphics.centeredText(font, popupError, width / 2, fy1 + 3, BAD);

        popupAdd.extractRenderState(graphics, mouseX, mouseY, a);
        popupCancel.extractRenderState(graphics, mouseX, mouseY, a);
    }

    @Override
    public void removed() {
        cancelSignIn();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}

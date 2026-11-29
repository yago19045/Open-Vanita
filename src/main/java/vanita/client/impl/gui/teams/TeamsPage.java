package vanita.client.impl.gui.teams;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.TextField;
import vanita.client.impl.gui.spotify.SpotifyDraw;
import vanita.client.impl.gui.spotify.SpotifyLayout.Rect;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.teams.PartyClient;
import vanita.client.impl.management.teams.PartyClient.PartyInvite;
import vanita.client.impl.management.teams.PartyClient.PartyRoom;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.Teams;
import vanita.client.impl.util.render.RenderUtil;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Dedicated ClickGUI page for the Teams & Party system.
 * Manage rooms, passwords, members, real-time coordinate sharing and anarchy safety confirmations.
 */
public final class TeamsPage {

    private interface Click {
        void at(double x, double y);
    }

    private record Hit(float x, float y, float w, float h, Click click) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final TextField createNameField = new TextField(32);
    private final TextField createPassField = new TextField(32);
    private final TextField joinNameField = new TextField(32);
    private final TextField joinPassField = new TextField(32);
    private final TextField addMemberField = new TextField(32);

    private boolean createShareCoords = false;
    private TextField focused;
    private String statusMessage = "";
    private boolean statusError = false;
    private long statusAt = 0;
    private long lastPollAt = 0;

    private int alpha = 255;

    public boolean typing() {
        return focused != null;
    }

    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, int alpha) {
        this.alpha = alpha;
        hits.clear();

        float screenW = g.guiWidth();
        float screenH = g.guiHeight();

        Teams teams = Teams.INSTANCE;
        if (teams != null && System.currentTimeMillis() - lastPollAt > 2000) {
            lastPollAt = System.currentTimeMillis();
            teams.pollServer();
        }

        // Header Title
        String title = "Teams & Party Management";
        int titleColor = text(true);
        write(g, title, (screenW - width(title)) / 2f, 18, titleColor);

        boolean inParty = teams != null && teams.getCurrentRoom() != null;
        String statusPill = inParty ? "● In Party: " + teams.getCurrentRoom().name() : "○ No Active Party";
        int pillColor = inParty ? argb(0x55FF55, 255) : argb(0xAAAAAA, 255);
        write(g, statusPill, (screenW - width(statusPill)) / 2f, 32, pillColor);

        // Flash message
        if (!statusMessage.isEmpty() && System.currentTimeMillis() - statusAt < 4000) {
            int msgCol = statusError ? argb(0xFF5555, 255) : argb(0x55FF55, 255);
            write(g, statusMessage, (screenW - width(statusMessage)) / 2f, 44, msgCol);
        }

        // Two panels layout
        float gap = 12;
        float margin = 26;
        float cardY = 56;
        float cardW = (screenW - margin * 2 - gap) / 2f;
        float cardH = screenH - cardY - 24;

        Rect leftRect = new Rect(margin, cardY, cardW, cardH);
        Rect rightRect = new Rect(margin + cardW + gap, cardY, cardW, cardH);

        card(g, leftRect);
        card(g, rightRect);

        if (teams == null) {
            write(g, "Teams module not loaded", leftRect.x() + 10, leftRect.y() + 10, muted());
            return;
        }

        // Render Left Panel (Room Controls)
        renderLeftPanel(g, leftRect, teams, inParty);

        // Render Right Panel (Members & Safety & Invites)
        renderRightPanel(g, rightRect, teams, inParty);
    }

    private void renderLeftPanel(GuiGraphicsExtractor g, Rect r, Teams teams, boolean inParty) {
        float x = r.x() + 12;
        float y = r.y() + 12;
        float contentW = r.w() - 24;

        if (inParty) {
            PartyRoom room = teams.getCurrentRoom();
            write(g, "Party Details", x, y, text(true));
            y += 18;
            write(g, "Room Name: " + room.name(), x, y, text(false));
            y += 14;
            String self = PartyClient.getSelfNick();
            boolean isOwner = room.owner().equalsIgnoreCase(self);
            write(g, "Owner: " + room.owner() + (isOwner ? " (You are Host)" : ""), x, y, muted());
            y += 14;
            write(g, "Coord Sync: " + (room.allowCoords() ? "Enabled (Warning Active)" : "Disabled"), x, y,
                    room.allowCoords() ? argb(0xFF5555, 255) : argb(0x55FF55, 255));
            y += 20;

            // Safety confirmation alert
            if (teams.isPendingConfirmation()) {
                RenderUtil.rect(g, x, y, x + contentW, y + 42, argb(0xFF2222, 100));
                outline(g, x, y, contentW, 42, argb(0xFF5555, 255));
                write(g, "SAFETY CONFIRMATION PENDING!", x + 6, y + 6, argb(0xFFFFFF, 255));
                write(g, "Coords syncing is restricted until confirmed.", x + 6, y + 18, argb(0xFFFF55, 255));
                button(g, x + 6, y + 26, contentW - 12, 12, "Confirm Safety (ENTENDO)", true, () -> {
                    teams.confirmSafety();
                    flash("Safety confirmed! Coords sync enabled.", false);
                });
                y += 50;
            }

            // Invite Player to Party
            write(g, "Invite Player to Party:", x, y, text(false));
            y += 14;
            float btnW = 75;
            field(g, addMemberField, x, y, contentW - btnW - 4, 16, "Player name");
            button(g, x + contentW - btnW, y, btnW, 16, "Invite Player", true, () -> {
                String name = addMemberField.text().trim();
                if (name.isEmpty()) {
                    flash("Enter a player name to invite", true);
                    return;
                }
                flash("Sending invite...", false);
                teams.invitePlayer(name, res -> {
                    flash(res.message(), !res.success());
                    if (res.success()) addMemberField.set("");
                });
            });
            y += 26;

            // Auto-friend toggle
            boolean af = teams.autoFriend.get();
            button(g, x, y, contentW, 16, "Auto-Friend Party Members: " + (af ? "ON" : "OFF"), af, () -> {
                teams.autoFriend.setValue(!af);
            });
            y += 22;

            // Leave button
            button(g, x, y, contentW, 18, "Leave Party Room", false, () -> {
                flash("Leaving party...", false);
                teams.leaveRoom(res -> flash(res.message(), !res.success()));
            });

        } else {
            // Not in party: Create or Join
            write(g, "Create Party Room", x, y, text(true));
            y += 18;
            field(g, createNameField, x, y, contentW, 15, "Room Name");
            y += 19;
            field(g, createPassField, x, y, contentW, 15, "Password (Optional)");
            y += 19;
            button(g, x, y, contentW, 15, "Share Coords: " + (createShareCoords ? "YES (Warning)" : "NO"), createShareCoords, () -> {
                createShareCoords = !createShareCoords;
            });
            y += 19;
            button(g, x, y, contentW, 16, "Create Room", true, () -> {
                String name = createNameField.text().trim();
                if (name.isEmpty()) {
                    flash("Room name cannot be empty!", true);
                    return;
                }
                flash("Creating room: " + name + "...", false);
                teams.createRoom(name, createPassField.text().trim(), createShareCoords, res -> {
                    flash(res.message(), !res.success());
                });
            });

            y += 30;
            write(g, "Join Existing Room", x, y, text(true));
            y += 18;
            field(g, joinNameField, x, y, contentW, 15, "Room Name");
            y += 19;
            field(g, joinPassField, x, y, contentW, 15, "Password (Required if set)");
            y += 19;
            button(g, x, y, contentW, 16, "Join Room", true, () -> {
                String name = joinNameField.text().trim();
                if (name.isEmpty()) {
                    flash("Room name cannot be empty!", true);
                    return;
                }
                flash("Joining room: " + name + "...", false);
                teams.joinRoom(name, joinPassField.text().trim(), res -> {
                    flash(res.message(), !res.success());
                });
            });
        }
    }

    private void renderRightPanel(GuiGraphicsExtractor g, Rect r, Teams teams, boolean inParty) {
        float x = r.x() + 12;
        float y = r.y() + 12;
        float contentW = r.w() - 24;
        float bottomY = r.bottom() - 60;

        write(g, "Party Members", x, y, text(true));
        y += 18;

        if (inParty) {
            PartyRoom room = teams.getCurrentRoom();
            write(g, "Total Members: " + room.members().size(), x, y, muted());
            y += 16;

            String self = PartyClient.getSelfNick();
            boolean amOwner = room.owner().equalsIgnoreCase(self);

            for (String member : room.members()) {
                boolean isOwner = member.equalsIgnoreCase(room.owner());
                boolean isSelf = member.equalsIgnoreCase(self);
                boolean isFriend = Manager.FRIEND != null && Manager.FRIEND.contains(member);
                String tag = (isOwner ? "[Host] " : "") + member + (isSelf ? " (You)" : "") + (isFriend && !isSelf ? " (Friend)" : "");
                int col = isOwner ? argb(0xFFAA00, 255) : isFriend ? argb(0x55FF55, 255) : text(false);
                write(g, "● " + tag, x + 4, y + 2, col);

                if (amOwner && !isSelf) {
                    button(g, x + contentW - 44, y, 40, 12, "Kick", false, () -> {
                        teams.kickPlayer(member, res -> flash(res.message(), !res.success()));
                    });
                }

                y += 16;
                if (y > bottomY - 50) break;
            }
        } else {
            write(g, "No party active.", x, y, muted());
            write(g, "Create or join a room on the left to sync members.", x, y + 14, muted());
            y += 40;
        }

        // Incoming Invites Section
        List<PartyInvite> invites = teams.getPendingInvites();
        if (!invites.isEmpty()) {
            if (inParty) y += 6;
            write(g, "Incoming Invites (" + invites.size() + "):", x, y, argb(0xFFFF55, 255));
            y += 16;

            for (PartyInvite inv : invites) {
                if (y > bottomY - 32) break;
                String invLabel = "• " + inv.roomName() + " (de " + inv.from() + ")";
                write(g, SpotifyDraw.fit(invLabel, contentW - 105), x + 2, y + 2, text(true));
                float btnX = x + contentW - 102;
                button(g, btnX, y, 48, 14, "Accept", true, () -> {
                    teams.acceptInvite(inv.roomName(), res -> flash(res.message(), !res.success()));
                });
                button(g, btnX + 52, y, 48, 14, "Decline", false, () -> {
                    teams.declineInvite(inv.roomName(), res -> flash("Invite declined", false));
                });
                y += 18;
            }
        }

        // Safety Monitor at bottom of Right panel
        outline(g, x, bottomY, contentW, 50, argb(accent(), 120));
        RenderUtil.rect(g, x, bottomY, x + contentW, bottomY + 50, argb(0x000000, 140));

        write(g, "Anarchy Coordinate Safety", x + 6, bottomY + 6, argb(accent(), 255));
        boolean sharing = inParty && teams.getCurrentRoom().allowCoords();
        write(g, "Sync Status: " + (sharing ? "SHARING (Party Only)" : "HIDDEN / DISABLED"),
                x + 6, bottomY + 20, sharing ? argb(0xFF5555, 255) : argb(0x55FF55, 255));
        write(g, "Coordinates are hidden on-screen to prevent stream leaking.", x + 6, bottomY + 34, muted());
    }

    private void flash(String message, boolean error) {
        this.statusMessage = message;
        this.statusError = error;
        this.statusAt = System.currentTimeMillis();
    }

    private void card(GuiGraphicsExtractor g, Rect r) {
        RenderUtil.rect(g, r.x(), r.y(), r.right(), r.bottom(), argb(0x000000, 130));
        outline(g, r.x(), r.y(), r.w(), r.h(), argb(accent(), 220));
    }

    private void outline(GuiGraphicsExtractor g, float x, float y, float w, float h, int color) {
        RenderUtil.rect(g, x, y, x + w, y + 1, color);
        RenderUtil.rect(g, x, y + h - 1, x + w, y + h, color);
        RenderUtil.rect(g, x, y + 1, x + 1, y + h - 1, color);
        RenderUtil.rect(g, x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    private void button(GuiGraphicsExtractor g, float x, float y, float w, float h, String label, boolean active, Runnable action) {
        boolean hover = inside(x, y, w, h);
        RenderUtil.rect(g, x, y, x + w, y + h, active ? argb(accent(), hover ? 255 : 200) : argb(0x000000, hover ? 200 : 140));
        outline(g, x, y, w, h, argb(accent(), hover ? 255 : 150));

        String shown = SpotifyDraw.fit(label, w - 4);
        write(g, shown, x + (w - width(shown)) / 2f, y + (h - fontH()) / 2f + 1, text(active));
        hit(x, y, w, h, action);
    }

    private void field(GuiGraphicsExtractor g, TextField field, float x, float y, float w, float h, String placeholder) {
        boolean active = focused == field;
        RenderUtil.rect(g, x, y, x + w, y + h, argb(0x000000, 170));
        outline(g, x, y, w, h, active ? argb(accent(), 255) : argb(0x808080, 200));

        float ty = y + (h - fontH()) / 2f + 1;
        String value = field.text();
        while (!value.isEmpty() && width(value + "_") > w - 8) value = value.substring(1);
        if (value.isEmpty() && !active) {
            write(g, placeholder, x + 4, ty, muted());
        } else {
            boolean blink = active && System.currentTimeMillis() / 500 % 2 == 0;
            write(g, value + (blink ? "_" : ""), x + 4, ty, text(false));
        }
        hit(x, y, w, h, () -> focused = field);
    }

    private void hit(float x, float y, float w, float h, Runnable action) {
        hits.add(new Hit(x, y, w, h, (cx, cy) -> action.run()));
    }

    private boolean inside(float x, float y, float w, float h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private int mouseX = 0;
    private int mouseY = 0;

    private void write(GuiGraphicsExtractor g, String s, float x, float y, int color) {
        Manager.FONT.draw(g, s, x, y, color, true);
    }

    private static int width(String s) {
        return Manager.FONT.width(s);
    }

    private static int fontH() {
        return Manager.FONT.height();
    }

    private int text(boolean strong) {
        return argb(0xFFFFFF, 255);
    }

    private int muted() {
        return argb(0xAAAAAA, 255);
    }

    private int accent() {
        Color color = GUI.INSTANCE.theme.get();
        return color.getRGB() & 0xFFFFFF;
    }

    private int argb(int rgb, int a) {
        return Math.round(a * alpha / 255f) << 24 | (rgb & 0xFFFFFF);
    }

    public void mouseClicked(double x, double y, int button) {
        this.mouseX = (int) x;
        this.mouseY = (int) y;
        focused = null;
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (hit.contains(x, y)) {
                    hit.click().at(x, y);
                    break;
                }
            }
        }
    }

    public void mouseScrolled(double x, double y, double amount) {
    }

    public boolean keyPressed(int key, boolean ctrl) {
        if (focused != null) {
            switch (key) {
                case InputConstants.KEY_ESCAPE -> focused = null;
                case InputConstants.KEY_BACKSPACE -> focused.backspace();
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> focused = null;
                case InputConstants.KEY_V -> {
                    if (ctrl && MC.keyboardHandler != null) {
                        focused.paste(MC.keyboardHandler.getClipboard());
                    }
                }
                default -> {}
            }
            return true;
        }
        return false;
    }

    public void charTyped(char c) {
        if (focused != null) focused.type(c);
    }
}

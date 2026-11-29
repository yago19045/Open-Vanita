package vanita.client.impl.gui.games;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.management.Manager;
import vanita.client.impl.gui.games.GameDraw.Box;
import vanita.client.impl.modules.categories.movement.NoSlow;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The ClickGUI's page below the modules: a carousel of small games, each card showing a live miniature of its game,
 * and the one being played. The game only runs while the page is on screen; leaving it pauses the game until a key
 * or click comes back.
 */
public final class GamesPage {

    /** Clear of the 14 px arrow at the top edge. */
    private static final float TOP = 20;
    private static final float MARGIN = 22;
    private static final float HEADER_H = 20;
    private static final float FOOTER_H = 12;
    /** Longer frames than this are a hitch, not time the game should catch up on. */
    private static final float MAX_DT = 0.05f;
    /** Room between the middle card and its neighbours, where the arrows sit. */
    private static final float SIDE_GAP = 30;
    private static final float SIDE_SCALE = 0.7f;
    private static final float SLIDE_SPEED = 12;
    private static final float PAD = 4;
    private static final float COUNTDOWN = 3;

    private final GameScores scores = GameScores.standard();
    private final List<GameScreen> games = List.of(
            new SnakeScreen(scores), new PongScreen(scores), new MinesScreen(scores),
            new PoolScreen(scores), new PinballScreen(scores), new PrismScreen(scores),
            new OrbScreen(scores), new StarlineScreen(scores), new ShardScreen(scores),
            new ChessScreen(scores), new PokerScreen(scores), new BlackjackScreen(scores),
            new UnoScreen(scores), new DominoScreen(scores), new TrucoScreen(scores)
    );
    private final GameDraw draw = new GameDraw();
    private GameScreen current;
    private boolean paused;
    private long lastFrame;
    /** The chosen card, counted without wrapping so the carousel always slides the short way round. */
    private int target;
    /** Where the carousel stands now, easing towards {@link #target}. */
    private float slide;
    /** Seconds left of the 3-2-1 before a real-time game runs. */
    private float countdown;

    public GamesPage() {
        GameSound.set(!scores.has(GameSound.SETTING) || scores.best(GameSound.SETTING) != 0);
    }

    /** The page takes the keyboard: A/D and the arrows pick a game, and games steer with WASD. */
    public boolean typing() {
        return true;
    }

    /** Leaving the page or closing the GUI: the game waits. */
    public void leave() {
        if (current != null) current.left();
        if (current != null && current.pausable()) paused = true;
        lastFrame = 0;
    }

    /** {@code live}: the page is the one shown and not sliding, so time passes for the game. */
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, int alpha, boolean live) {
        draw.begin(g, mouseX, mouseY, alpha);
        float width = g.guiWidth();
        float height = g.guiHeight();
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : Math.min(MAX_DT, (now - lastFrame) / 1e9f);
        lastFrame = live ? now : 0;
        if (current == null) {
            renderMenu(width, height, dt);
            return;
        }
        if (live && !paused) {
            if (countdown > 0) {
                float before = countdown;
                countdown -= dt;
                if ((int) Math.ceil(before) != (int) Math.ceil(countdown)) {
                    if (countdown > 0) GameSound.blip(1.0f);
                    else GameSound.blip(2.0f);
                }
            } else {
                current.update(dt);
            }
        }

        Box header = new Box(MARGIN, TOP, width - 2 * MARGIN, HEADER_H);
        draw.card(header);
        float textY = header.y() + (HEADER_H - draw.fontH()) / 2f + 1;
        draw.button(new Box(header.x() + 3, header.y() + 3, 44, HEADER_H - 6), "< Menu", false, this::back);
        draw.centered(current.title(), header.x() + header.w() / 2, textY, draw.argb(draw.accent(), 255));
        String status = current.status();
        draw.write(status, header.right() - 6 - draw.width(status), textY, draw.text());

        Box area = playArea(width, height);
        current.render(draw, area);
        if (paused) draw.banner(area, "Paused", "Click or press a key to go on");
        else if (countdown > 0) countdownOver(area);
        draw.centered("Esc  menu      R  restart      P  pause", width / 2, height - FOOTER_H + 1, draw.muted());
    }

    /** The big number of the 3-2-1, shrinking as each second runs out. */
    private void countdownOver(Box area) {
        int n = (int) Math.ceil(countdown);
        float part = countdown - (n - 1);
        float scale = 2.5f + part * 1.5f;
        GuiGraphicsExtractor g = draw.graphics();
        g.pose().pushMatrix();
        g.pose().translate(area.x() + area.w() / 2, area.y() + area.h() / 2);
        g.pose().scale(scale, scale);
        draw.centered(String.valueOf(n), 0, -draw.fontH() / 2f, draw.argb(draw.accent(), (int) (255 * Math.min(1, part * 2))));
        g.pose().popMatrix();
    }

    /** Where a game is drawn while played; the menu's miniatures are laid out for the same size. */
    private static Box playArea(float width, float height) {
        float top = TOP + HEADER_H + 6;
        return new Box(MARGIN, top, width - 2 * MARGIN, height - top - FOOTER_H - 6);
    }

    private void renderMenu(float width, float height, float dt) {
        slide += (target - slide) * Math.min(1, dt * SLIDE_SPEED);
        if (Math.abs(target - slide) < 0.001f) slide = target;

        draw.centered("Games", width / 2, TOP, draw.argb(draw.accent(), 255));
        draw.button(new Box(width - MARGIN - 62, TOP - 3, 62, 14), GameSound.on() ? "Sound: On" : "Sound: Off", GameSound.on(), this::toggleSound);
        Box full = playArea(width, height);
        float aspect = full.w() / full.h();
        float infoH = info();
        float top = TOP + draw.fontH() + 10;
        float bottom = height - 30;
        float cardW = Math.min(width * 0.5f, (bottom - top - infoH - 2 * PAD) * aspect + 2 * PAD);
        float cardH = (cardW - 2 * PAD) / aspect + infoH + 2 * PAD;
        float cx = width / 2;
        float cy = top + (bottom - top) / 2;
        float step = cardW / 2 + SIDE_GAP + cardW * SIDE_SCALE / 2;

        // Far cards first, so the middle one is drawn, and clicked, on top.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < games.size(); i++) {
            if (Math.abs(offset(i)) < 2.5f) order.add(i);
        }
        order.sort(Comparator.comparingDouble(i -> -Math.abs(offset(i))));
        for (int i : order) {
            float o = offset(i);
            float away = Math.min(1, Math.abs(o));
            float scale = 1 - (1 - SIDE_SCALE) * away;
            Box card = new Box(cx + o * step - cardW * scale / 2, cy - cardH * scale / 2, cardW * scale, cardH * scale);
            GameScreen game = games.get(i);
            card(game, card, scale, full, away);
            if (Math.abs(o) < 0.5f) {
                draw.hit(card, () -> open(game));
            } else {
                int jump = Math.round(o);
                draw.hit(card, () -> move(jump));
            }
        }

        arrow(new Box(cx - cardW / 2 - SIDE_GAP / 2 - 8, cy - 12, 16, 24), -1);
        arrow(new Box(cx + cardW / 2 + SIDE_GAP / 2 - 8, cy - 12, 16, 24), 1);

        int chosen = selectedIndex();
        float dotsW = (games.size() - 1) * 8;
        for (int i = 0; i < games.size(); i++) {
            boolean on = i == chosen;
            draw.circle(cx - dotsW / 2 + i * 8, bottom + 8, on ? 2.2f : 1.5f, on ? draw.argb(draw.accent(), 255) : draw.argb(0xFFFFFF, 90));
        }
        draw.centered("A / D or arrows to choose      Enter to play", cx, bottom + 15, draw.muted());
    }

    /** The text strip under a card's miniature: title, blurb and best. */
    private float info() {
        return draw.fontH() * 3 + 14;
    }

    /** {@code away}: 0 for the middle card, 1 for its neighbours, which are dimmed. */
    private void card(GameScreen game, Box card, float scale, Box full, float away) {
        draw.card(card);
        float pad = PAD * scale;
        float infoH = info() * scale;
        Box shot = new Box(card.x() + pad, card.y() + pad, card.w() - 2 * pad, card.h() - 2 * pad - infoH);
        draw.rect(shot.x(), shot.y(), shot.right(), shot.bottom(), draw.argb(0x000000, 120));
        draw.beginPreview(shot, new Box(0, 0, full.w(), full.h()));
        game.render(draw, new Box(0, 0, full.w(), full.h()));
        draw.endPreview();

        // The text scales with the card, so the neighbours read as smaller copies of the middle one.
        GuiGraphicsExtractor g = draw.graphics();
        g.pose().pushMatrix();
        g.pose().translate(shot.x(), shot.bottom());
        g.pose().scale(scale, scale);
        float w = shot.w() / scale;
        float line = draw.fontH() + 3;
        draw.write(game.title(), 2, 5, draw.argb(draw.accent(), 255));
        if (away < 0.5f) {
            String play = "Enter to play";
            draw.write(play, w - 2 - draw.width(play), 5, draw.text());
        }
        draw.write(fit(game.blurb(), w - 4), 2, 5 + line, draw.text());
        draw.write(game.best(scores), 2, 5 + 2 * line, draw.muted());
        g.pose().popMatrix();

        if (away > 0) draw.rect(card.x(), card.y(), card.right(), card.bottom(), draw.argb(0x000000, (int) (130 * away)));
        else draw.outline(card.inset(-1), draw.argb(draw.accent(), 200));
    }

    private void arrow(Box b, int dir) {
        boolean hover = draw.hover(b);
        int color = draw.argb(hover ? draw.accent() : 0xFFFFFF, hover ? 255 : 170);
        float cx = b.x() + b.w() / 2;
        float cy = b.y() + b.h() / 2;
        float tip = cx + dir * 4;
        float back = cx - dir * 4;
        draw.line(back, cy - 7, tip, cy, 2, color);
        draw.line(tip, cy, back, cy + 7, 2, color);
        draw.hit(b, () -> move(dir));
    }

    private void move(int by) {
        target += by;
        GameSound.tick();
    }

    private void toggleSound() {
        GameSound.set(!GameSound.on());
        scores.set(GameSound.SETTING, GameSound.on() ? 1 : 0);
        GameSound.click();
    }

    /** Card {@code i}'s place from the middle in cards, wrapped so the list goes round. */
    private float offset(int i) {
        int n = games.size();
        float o = i - slide;
        return o - n * (float) Math.floor((o + n / 2f) / n);
    }

    private int selectedIndex() {
        return Math.floorMod(target, games.size());
    }

    private String fit(String s, float room) {
        if (draw.width(s) <= room) return s;
        while (!s.isEmpty() && draw.width(s + "..") > room) s = s.substring(0, s.length() - 1);
        return s + "..";
    }

    private void open(GameScreen game) {
        current = game;
        paused = false;
        game.reset();
        countdown = game.realtime() ? COUNTDOWN : 0;
        GameSound.click();
    }

    /** Shows the screen of the online match's game, which follows the match while it lasts. */
    public void showOnlineMatch() {
        OnlineMatch match = OnlineMatch.current();
        if (match == null) return;
        for (int i = 0; i < games.size(); i++) {
            if (!match.game().equals(games.get(i).onlineGame())) continue;
            current = games.get(i);
            target = i;
            slide = i;
            paused = false;
            countdown = 0;
            return;
        }
    }

    /** After a pause, a real-time game counts in again so the player is ready. */
    private void resume() {
        paused = false;
        if (current != null && current.realtime()) countdown = COUNTDOWN;
    }

    private void back() {
        if (current != null) current.closed();
        current = null;
        paused = false;
    }

    public void mouseClicked(double x, double y, int button) {
        if (paused) {
            resume();
            return;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT && draw.click(x, y)) return;
        if (countdown > 0) return;
        if (current != null) current.mouseClicked(x, y, button);
    }

    /** The wheel turns the carousel. */
    public void mouseScrolled(double vertical) {
        if (current == null && vertical != 0) move(vertical > 0 ? -1 : 1);
    }

    public boolean charTyped(char chr) {
        if (current != null) {
            current.charTyped(chr);
            return true;
        }
        return false;
    }

    /** False when the page has no use for the key, so Escape can take the GUI back to the modules. */
    public boolean keyPressed(int key) {
        if (current == null) {
            NoSlow noSlow = Manager.MODULE.get(NoSlow.class);
            boolean guiMove = noSlow != null && noSlow.isEnabled() && noSlow.guiMove.get();
            if (key == InputConstants.KEY_LEFT || (!guiMove && key == InputConstants.KEY_A)) {
                move(-1);
                return true;
            }
            if (key == InputConstants.KEY_RIGHT || (!guiMove && key == InputConstants.KEY_D)) {
                move(1);
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
                open(games.get(selectedIndex()));
                return true;
            }
            return false;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            back();
            return true;
        }
        if (paused) {
            resume();
            return true;
        }
        if (key == InputConstants.KEY_P) {
            if (current.pausable()) paused = true;
            return true;
        }
        if (key == InputConstants.KEY_R) {
            current.reset();
            // a live online match is not restarted, so no count freezes its screen
            countdown = current.realtime() && current.pausable() ? COUNTDOWN : 0;
            return true;
        }
        // Keys pressed during the count would turn the snake or drop a piece before the game starts.
        if (countdown > 0) return true;
        current.keyPressed(key);
        return true;
    }
}

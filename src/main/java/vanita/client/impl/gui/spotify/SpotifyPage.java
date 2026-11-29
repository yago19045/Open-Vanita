package vanita.client.impl.gui.spotify;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.spotify.SpotifyLayout.Rect;
import vanita.client.impl.gui.TextField;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.modules.categories.client.Spotify;
import vanita.client.impl.spotify.CoverCache;
import vanita.client.impl.spotify.SpotifyAuth;
import vanita.client.impl.spotify.SpotifyJson.Playback;
import vanita.client.impl.spotify.SpotifyJson.Playlist;
import vanita.client.impl.spotify.SpotifyJson.Track;
import vanita.client.impl.spotify.SpotifyState;
import vanita.client.impl.spotify.meter.MeterRenderer;
import vanita.client.impl.util.render.Marquee;
import vanita.client.impl.util.render.RenderUtil;
import vanita.client.impl.util.render.Shapes;

import java.awt.Color;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The Spotify page of the ClickGUI. Drawn from {@link SpotifyState}; every clickable area is recorded while
 * drawing, so a click always lands on what was on screen.
 */
public final class SpotifyPage {

    private static final int TRACK_ROW = 22;
    private static final int PLAYLIST_ROW = 20;
    private static final float SCROLL_STEP = 20;
    /** The cover at the start of a track's row. */
    private static final int THUMB = 18;
    private static final int MAX_QUEUE = 20;
    private static final int NO_COUNT = -1;
    private static final int CONNECTED_DOT = 0x1ED760;
    private static final long WAITING_MS = 1400;
    private static final String DASHBOARD = "https://developer.spotify.com/dashboard";

    private enum Tab { Playlists, Search, Queue }

    private enum Icon { PLAY, PAUSE, NEXT, PREVIOUS, BACK, SHUFFLE, REPEAT, VOLUME, PLUS, SEARCH }

    private interface Click {
        void at(double x, double y);
    }

    private record Hit(float x, float y, float w, float h, Click click) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private record ScrollArea(Rect rect, String key) {
    }

    private interface RowDrawer {
        void draw(int index, float x, float y, float w, float h);
    }

    private final SpotifyState state = SpotifyState.get();
    private final List<Hit> hits = new ArrayList<>();
    private final List<ScrollArea> scrollAreas = new ArrayList<>();
    private final Map<String, Float> scroll = new HashMap<>();
    private final TextField clientIdField = new TextField(64);
    private final TextField searchField = new TextField(100);
    private TextField focused;
    private Tab tab = Tab.Playlists;
    private boolean tabs;
    /** While a list draws: rows are clickable only inside it. */
    private Rect clip;
    /** The volume slider being dragged, or null. */
    private Rect volumeDrag;
    private int mouseX;
    private int mouseY;
    private int alpha;

    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, int alpha) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.alpha = alpha;
        hits.clear();
        scrollAreas.clear();
        String clientId = Spotify.INSTANCE.clientId();
        state.ensureStarted(clientId);
        state.demandPage();
        int w = g.guiWidth();
        int h = g.guiHeight();
        if (clientId.isEmpty()) {
            drawSetup(g, w, h);
            return;
        }
        switch (state.status()) {
            case DISCONNECTED -> drawConnect(g, w, h, clientId);
            case CONNECTING -> drawConnecting(g, w, h);
            case CONNECTED -> drawConnected(g, w, h);
        }
    }

    // ---- screens ----

    private void drawSetup(GuiGraphicsExtractor g, int w, int h) {
        int header = GUI.INSTANCE.rowHeight();
        float cw = Math.min(340, w - 2 * SpotifyLayout.MARGIN_X);
        float ch = header + 108;
        Rect r = new Rect((w - cw) / 2, (h - ch) / 2f, cw, ch);
        panel(g, r, "Spotify Setup", NO_COUNT);
        float x = r.x() + 10;
        float y = r.y() + header + 7;
        float inner = cw - 20;
        String[] steps = {
                "Create an app at developer.spotify.com/dashboard",
                "Add the redirect URI " + SpotifyAuth.REDIRECT_URI,
                "Tick Web API, save, then paste its Client ID here"};
        for (int i = 0; i < steps.length; i++) {
            step(g, i + 1, steps[i], x, y, inner);
            y += 12;
        }
        y += 4;
        float openW = width("Open dashboard") + 10;
        button(g, x, y, openW, 14, "Open dashboard", false, () -> Blaze3D.openUri(URI.create(DASHBOARD)));
        float copyW = width("Copy redirect URI") + 10;
        button(g, x + openW + 4, y, copyW, 14, "Copy redirect URI", false, () -> {
            MC.keyboardHandler.setClipboard(SpotifyAuth.REDIRECT_URI);
            state.showInfo("Redirect URI copied");
        });
        y += 22;
        float saveW = width("Save") + 14;
        field(g, clientIdField, x, y, inner - saveW - 4, 15, 4, "Client ID (Ctrl+V to paste)");
        button(g, x + inner - saveW, y, saveW, 15, "Save", true, this::saveClientId);
        y += 21;
        message(g, x, y, inner);
    }

    private void step(GuiGraphicsExtractor g, int number, String s, float x, float y, float w) {
        Shapes.rounded(g, x, y - 1, x + 9, y + 8, 4.5f, argb(accent(), 200));
        centered(g, Integer.toString(number), x + 4.5f, y, argb(0xFFFFFF, 255));
        scroll(g, s, x + 13, y, w - 13, muted(), true);
    }

    private void drawConnect(GuiGraphicsExtractor g, int w, int h, String clientId) {
        int header = GUI.INSTANCE.rowHeight();
        float cw = Math.min(280, w - 2 * SpotifyLayout.MARGIN_X);
        float ch = header + 70;
        Rect r = new Rect((w - cw) / 2, (h - ch) / 2f, cw, ch);
        panel(g, r, "Spotify", NO_COUNT);
        float x = r.x() + 10;
        float y = r.y() + header + 7;
        float inner = cw - 20;
        scroll(g, "Control the Spotify app on your PC or phone.", x, y, inner, muted(), true);
        y += 11;
        scroll(g, "Playback control needs Spotify Premium.", x, y, inner, muted(), true);
        y += 15;
        float connectW = width("Connect") + 20;
        button(g, x, y, connectW, 16, "Connect", true, () -> state.connect(clientId));
        float changeW = width("Change Client ID") + 10;
        button(g, x + connectW + 4, y, changeW, 16, "Change Client ID", false, () -> {
            clientIdField.set(clientId);
            Spotify.INSTANCE.clientId.set("");
        });
        y += 22;
        message(g, x, y, inner);
    }

    private void drawConnecting(GuiGraphicsExtractor g, int w, int h) {
        int header = GUI.INSTANCE.rowHeight();
        float cw = Math.min(280, w - 2 * SpotifyLayout.MARGIN_X);
        float ch = header + 52;
        Rect r = new Rect((w - cw) / 2, (h - ch) / 2f, cw, ch);
        panel(g, r, "Spotify", NO_COUNT);
        float x = r.x() + 10;
        float y = r.y() + header + 7;
        float inner = cw - 20;
        scroll(g, "Finish the login in your browser...", x, y, inner, muted(), true);
        y += 13;
        waiting(g, x, y, inner);
        y += 9;
        button(g, x, y, width("Cancel") + 16, 16, "Cancel", false, state::cancelConnect);
    }

    /** A piece of bar running across {@code w}: nobody knows how long the browser takes. */
    private void waiting(GuiGraphicsExtractor g, float x, float y, float w) {
        RenderUtil.rect(g, x, y, x + w, y + 2, argb(0xFFFFFF, 50));
        float piece = w * 0.3f;
        float from = x - piece + (w + piece) * (System.currentTimeMillis() % WAITING_MS) / (float) WAITING_MS;
        RenderUtil.rect(g, Math.max(x, from), y, Math.min(x + w, from + piece), y + 2, argb(accent(), 255));
    }

    private void drawConnected(GuiGraphicsExtractor g, int w, int h) {
        SpotifyLayout layout = SpotifyLayout.of(w, h);
        tabs = layout.tabs();
        Playback playback = state.playback();
        Track track = playback == null ? null : playback.track();
        Rect cover = SpotifyLayout.cover(layout.center(), h, GUI.INSTANCE.rowHeight());
        MeterRenderer.page(g, Spotify.INSTANCE, track, w, h, cover, alpha);
        if (tabs) {
            Rect side = layout.side();
            panel(g, side, tab.name(), switch (tab) {
                case Playlists -> playlistCount();
                case Search -> state.searchResults().size();
                case Queue -> queueCount();
            });
            Rect body = body(side);
            float tabW = (body.w() - 12) / 3f;
            for (Tab each : Tab.values()) {
                button(g, body.x() + 4 + each.ordinal() * (tabW + 2), body.y() + 3, tabW, 14, each.name(), tab == each, () -> tab = each);
            }
            Rect content = new Rect(body.x(), body.y() + 18, body.w(), body.h() - 18);
            switch (tab) {
                case Playlists -> drawPlaylists(g, content);
                case Search -> drawSearch(g, content);
                case Queue -> drawQueue(g, content);
            }
        } else {
            panel(g, layout.side(), "Playlists", playlistCount());
            drawPlaylists(g, body(layout.side()));
            panel(g, layout.search(), "Search", state.searchResults().size());
            drawSearch(g, body(layout.search()));
            panel(g, layout.queue(), "Queue", queueCount());
            drawQueue(g, body(layout.queue()));
        }
        panel(g, layout.center(), "Now Playing", NO_COUNT);
        drawNowPlaying(g, layout.center(), cover, playback, track);
        drawBottom(g, layout.bottom());
    }

    private int playlistCount() {
        return state.openPlaylist() == null ? state.playlists().size() + 1 : state.openTracks().size();
    }

    private int queueCount() {
        return Math.min(MAX_QUEUE, state.queue().size());
    }

    // ---- cards ----

    private void drawNowPlaying(GuiGraphicsExtractor g, Rect c, Rect cover, Playback playback, Track track) {
        long now = System.currentTimeMillis();
        float middle = c.x() + c.w() / 2;
        drawCover(g, track, cover);
        float y = cover.bottom() + 6;
        if (track == null) {
            centered(g, "Nothing playing", middle, y, text(true));
            scrollCentered(g, "Pick a song, or press play on your phone", middle, y + 11, c.w() - 16, muted(), true);
        } else {
            scrollCentered(g, track.name(), middle, y, c.w() - 16, text(true), true);
            y += 11;
            scrollCentered(g, track.artists(), middle, y, c.w() - 16, muted(), true);
            y += 13;

            int position = playback.progressAt(now);
            int duration = track.durationMs();
            String passed = SpotifyDraw.time(position);
            String total = SpotifyDraw.time(duration);
            float label = Math.max(width(passed), width(total));
            float barX = c.x() + 15 + label;
            float barW = c.w() - 2 * (15 + label);
            float barY = y + fontH() / 2f - 2;
            write(g, passed, barX - 5 - width(passed), y, muted());
            write(g, total, barX + barW + 5, y, muted());
            bar(g, barX, barY, barW, 3, duration <= 0 ? 0 : position / (float) duration, inside(barX, barY - 4, barW, 11));
            clickAt(barX, barY - 4, barW, 11, (cx, cy) -> state.seek((int) (duration * clamp01((float) ((cx - barX) / barW)))));
            y += 13;

            boolean one = playback.repeat().equals("track");
            toggle(g, Icon.SHUFFLE, middle - 57, y + 5, 12, playback.shuffle(), state::toggleShuffle);
            iconButton(g, Icon.PREVIOUS, middle - 33, y + 4, 14, state::previous);
            playButton(g, middle - 11, y, 22, 22, playback.playing());
            iconButton(g, Icon.NEXT, middle + 19, y + 4, 14, state::next);
            toggle(g, Icon.REPEAT, middle + 45, y + 5, 12, !playback.repeat().equals("off"), state::cycleRepeat);
            if (one) write(g, "1", middle + 58, y + 2, argb(accent(), 255));
            y += 26;

            float deviceX = c.x() + 8;
            float deviceW = c.w() - 16;
            if (playback.volume() >= 0) {
                float sliderW = Math.max(40, c.w() * 0.36f);
                float sliderX = c.right() - 8 - sliderW;
                icon(g, Icon.VOLUME, sliderX - 12, y + 2, 10, muted());
                volume(g, sliderX, y, sliderW, playback.volume());
                deviceW = sliderX - 16 - deviceX;
            }
            if (!playback.deviceName().isEmpty() && deviceW > 10) {
                scroll(g, playback.deviceName(), deviceX, y + 3, deviceW, muted(), true);
            }
        }
        banner(g, c, now);
    }

    private void drawCover(GuiGraphicsExtractor g, Track track, Rect cover) {
        Shapes.rounded(g, cover.x() - 2, cover.y() - 2, cover.right() + 2, cover.bottom() + 3, 3, argb(0x000000, 90));
        if (track == null || !CoverCache.get().draw(g, track.largeImage(), cover.x(), cover.y(), Math.round(cover.w()), alpha)) {
            RenderUtil.rect(g, cover.x(), cover.y(), cover.right(), cover.bottom(), argb(accent(), 40));
            float size = cover.w() * 0.4f;
            icon(g, Icon.PLAY, cover.x() + (cover.w() - size) / 2, cover.y() + (cover.h() - size) / 2, size, argb(0xFFFFFF, 70));
        }
        outline(g, cover.x(), cover.y(), cover.w(), cover.h(), argb(0xFFFFFF, 40));
    }

    private void drawPlaylists(GuiGraphicsExtractor g, Rect r) {
        Playlist open = state.openPlaylist();
        if (open == null) {
            List<Playlist> lists = state.playlists();
            Rect area = new Rect(r.x() + 2, r.y() + 3, r.w() - 4, r.h() - 6);
            list(g, area, "playlists", lists.size() + 1, PLAYLIST_ROW, (i, x, y, w, h) -> {
                Playlist playlist = i == 0 ? SpotifyState.LIKED : lists.get(i - 1);
                boolean hover = inside(x, y, w, h);
                row(g, x, y, w, h, false, () -> {
                    state.openPlaylist(playlist);
                    scroll.put("tracks", 0f);
                });
                if (i == 0) {
                    g.fillGradient(Math.round(x + 4), Math.round(y + 2), Math.round(x + 20), Math.round(y + 18), argb(0x4A39EA, 255), argb(0x8FD4C9, 255));
                } else if (!CoverCache.get().draw(g, playlist.imageUrl(), x + 4, y + 2, 16, alpha)) {
                    RenderUtil.rect(g, x + 4, y + 2, x + 20, y + 18, argb(0xFFFFFF, 30));
                }
                scroll(g, playlist.name(), x + 24, y + (h - fontH()) / 2f + 1, w - 38, text(false), hover);
                if (hover) icon(g, Icon.PLAY, x + w - 11, y + (h - 7) / 2f, 7, muted());
            });
        } else {
            iconPill(g, Icon.BACK, r.x() + 4, r.y() + 3, 14, 13, state::closePlaylist);
            scroll(g, open.name(), r.x() + 22, r.y() + 5, r.w() - 28, text(true), true);
            Rect area = new Rect(r.x() + 2, r.y() + 19, r.w() - 4, r.h() - 22);
            List<Track> tracks = state.openTracks();
            if (state.loadingTracks()) write(g, "Loading...", area.x() + 4, area.y() + 4, muted());
            list(g, area, "tracks", tracks.size(), TRACK_ROW, (i, x, y, w, h) -> {
                Track track = tracks.get(i);
                row(g, x, y, w, h, current(track), () -> play(open, tracks, i));
                trackLine(g, track, x + 2, y, w - 4, current(track), true);
            });
        }
    }

    private void play(Playlist open, List<Track> tracks, int index) {
        if (open == SpotifyState.LIKED || open.uri().isEmpty()) state.playList(tracks, index);
        else state.playInContext(open.uri(), tracks.get(index).uri());
    }

    private void drawSearch(GuiGraphicsExtractor g, Rect r) {
        field(g, searchField, r.x() + 4, r.y() + 3, r.w() - 8, 15, 16, "Song or artist, then Enter");
        icon(g, Icon.SEARCH, r.x() + 8, r.y() + 6, 9, muted());
        Rect area = new Rect(r.x() + 2, r.y() + 21, r.w() - 4, r.h() - 24);
        List<Track> results = state.searchResults();
        if (state.searching()) write(g, "Searching...", area.x() + 4, area.y() + 4, muted());
        list(g, area, "search", results.size(), TRACK_ROW, (i, x, y, w, h) -> {
            Track track = results.get(i);
            row(g, x, y, w, h, current(track), () -> state.playList(results, i));
            trackLine(g, track, x + 2, y, w - 22, current(track), false);
            float px = x + w - 17;
            boolean hover = inside(px, y + 4, 14, 14);
            Shapes.rounded(g, px, y + 4, px + 14, y + 18, 7, argb(hover ? accent() : 0xFFFFFF, hover ? 200 : 40));
            icon(g, Icon.PLUS, px + 3, y + 7, 8, text(false));
            hit(px, y + 4, 14, 14, () -> state.addToQueue(track));
        });
    }

    private void drawQueue(GuiGraphicsExtractor g, Rect r) {
        List<Track> queue = state.queue();
        int count = queueCount();
        Rect area = new Rect(r.x() + 2, r.y() + 3, r.w() - 4, r.h() - 6);
        if (count == 0) write(g, "Nothing queued", area.x() + 4, area.y() + 4, muted());
        list(g, area, "queue", count, TRACK_ROW, (i, x, y, w, h) -> trackLine(g, queue.get(i), x + 2, y, w - 4, false, true));
    }

    private void drawBottom(GuiGraphicsExtractor g, Rect b) {
        card(g, b);
        float middle = b.y() + b.h() / 2;
        Shapes.rounded(g, b.x() + 5, middle - 2, b.x() + 9, middle + 2, 2, argb(CONNECTED_DOT, 255));
        String name = state.userName();
        write(g, name.isEmpty() ? "Connected" : "Connected as " + name, b.x() + 13, middle - fontH() / 2f + 1, muted());
        float w = width("Disconnect") + 10;
        button(g, b.right() - w - 1, b.y() + 1, w, b.h() - 2, "Disconnect", false, state::disconnect);
    }

    // ---- pieces ----

    /** A card as a ClickGUI column: the title in a header, like the module categories. */
    private void panel(GuiGraphicsExtractor g, Rect r, String name, int count) {
        int header = GUI.INSTANCE.rowHeight();
        RenderUtil.rect(g, r.x(), r.y(), r.right(), r.bottom(), argb(0x000000, 100));
        RenderUtil.rect(g, r.x(), r.y(), r.right(), r.y() + header, argb(accent(), GUI.INSTANCE.theme.get().getAlpha()));
        float textY = r.y() + GUI.INSTANCE.getTextOffset();
        write(g, name, r.x() + 3, textY, argb(0xFFFFFF, 255));
        if (count != NO_COUNT && GUI.INSTANCE.showCount.get()) {
            String number = Integer.toString(count);
            float cx = r.right() - 3 - width("[" + number + "]");
            write(g, "[", cx, textY, argb(0xAAAAAA, 255));
            write(g, number, cx + width("["), textY, argb(0xFFFFFF, 255));
            write(g, "]", cx + width("[" + number), textY, argb(0xAAAAAA, 255));
        }
        if (GUI.INSTANCE.outline.get()) outline(g, r.x(), r.y(), r.w(), r.h(), argb(accent(), 255));
    }

    /** What is left of a panel under its header. */
    private static Rect body(Rect r) {
        int header = GUI.INSTANCE.rowHeight();
        return new Rect(r.x(), r.y() + header, r.w(), r.h() - header);
    }

    private void list(GuiGraphicsExtractor g, Rect area, String key, int count, int rowH, RowDrawer drawer) {
        float max = Math.max(0, count * rowH - area.h());
        float offset = Math.max(0, Math.min(max, scroll.getOrDefault(key, 0f)));
        scroll.put(key, offset);
        scrollAreas.add(new ScrollArea(area, key));
        // The rows stop short of the scrollbar.
        float rowW = max > 0 ? area.w() - 4 : area.w();
        clip = area;
        g.enableScissor(Math.round(area.x()), Math.round(area.y()), Math.round(area.right()), Math.round(area.bottom()));
        for (int i = (int) (offset / rowH); i < count; i++) {
            float y = area.y() + i * rowH - offset;
            if (y >= area.bottom()) break;
            drawer.draw(i, area.x(), y, rowW, rowH);
        }
        g.disableScissor();
        clip = null;
        if (max > 0) {
            float barH = Math.max(10, area.h() * area.h() / (count * rowH));
            float barY = area.y() + (area.h() - barH) * (offset / max);
            RenderUtil.rect(g, area.right() - 2, barY, area.right(), barY + barH, argb(accent(), 255));
        }
    }

    private void row(GuiGraphicsExtractor g, float x, float y, float w, float h, boolean selected, Runnable action) {
        boolean hover = inside(x, y, w, h);
        if (hover || selected) RenderUtil.rect(g, x, y, x + w, y + h, argb(selected ? accent() : 0xFFFFFF, hover ? 40 : 25));
        if (selected) RenderUtil.rect(g, x, y, x + 1, y + h, argb(accent(), 255));

        hit(x, y, w, h, action);
    }

    /** The cover, the name over the artists and, with {@code time}, the length at the end. */
    private void trackLine(GuiGraphicsExtractor g, Track track, float x, float y, float w, boolean current, boolean time) {
        boolean hover = inside(x, y, w, TRACK_ROW);
        float thumbX = x + 1;
        float thumbY = y + (TRACK_ROW - THUMB) / 2f;
        if (!CoverCache.get().draw(g, track.smallImage(), thumbX, thumbY, THUMB, alpha)) {
            RenderUtil.rect(g, thumbX, thumbY, thumbX + THUMB, thumbY + THUMB, argb(0xFFFFFF, 30));
        }
        if (current) playingMark(g, thumbX, thumbY, THUMB);
        float textX = thumbX + THUMB + 4;
        float textW = x + w - textX;
        if (time && track.durationMs() > 0) {
            String length = SpotifyDraw.time(track.durationMs());
            write(g, length, x + w - width(length), y + (TRACK_ROW - fontH()) / 2f + 1, muted());
            textW -= width(length) + 4;
        }
        scroll(g, track.name(), textX, y + 2, textW, current ? argb(accent(), 255) : text(false), hover);
        scroll(g, track.artists(), textX, y + 12, textW, muted(), hover);
    }

    /** Over the current song's cover: bars dancing while it plays, a pause sign when it does not. */
    private void playingMark(GuiGraphicsExtractor g, float x, float y, float size) {
        RenderUtil.rect(g, x, y, x + size, y + size, argb(0x000000, 130));
        Playback playback = state.playback();
        if (playback == null || !playback.playing()) {
            icon(g, Icon.PAUSE, x + (size - 10) / 2f, y + (size - 10) / 2f, 10, argb(0xFFFFFF, 255));
            return;
        }
        double t = System.currentTimeMillis() / 260.0;
        float bottom = y + size - 4;
        for (int i = 0; i < 3; i++) {
            float height = (size - 8) * (0.35f + 0.65f * (float) Math.abs(Math.sin(t + i * 1.4)));
            float bx = x + size / 2f - 5 + i * 4;
            RenderUtil.rect(g, bx, bottom - height, bx + 2, bottom, argb(accent(), 255));
        }
    }

    private boolean current(Track track) {
        Playback playback = state.playback();
        return playback != null && playback.track() != null && playback.track().uri().equals(track.uri());
    }

    /** A card without a title. */
    private void card(GuiGraphicsExtractor g, Rect r) {
        RenderUtil.rect(g, r.x(), r.y(), r.right(), r.bottom(), argb(0x000000, 100));
        if (GUI.INSTANCE.outline.get()) outline(g, r.x(), r.y(), r.w(), r.h(), argb(accent(), 255));
    }

    private void outline(GuiGraphicsExtractor g, float x, float y, float w, float h, int color) {
        RenderUtil.rect(g, x, y, x + w, y + 1, color);
        RenderUtil.rect(g, x, y + h - 1, x + w, y + h, color);
        RenderUtil.rect(g, x, y + 1, x + 1, y + h - 1, color);
        RenderUtil.rect(g, x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    private void pill(GuiGraphicsExtractor g, float x, float y, float w, float h, boolean active, boolean hover) {
        RenderUtil.rect(g, x, y, x + w, y + h, active ? argb(accent(), hover ? 255 : 200) : argb(0x000000, hover ? 200 : 140));
        outline(g, x, y, w, h, argb(accent(), hover ? 255 : 150));

    }

    private void button(GuiGraphicsExtractor g, float x, float y, float w, float h, String label, boolean active, Runnable action) {
        pill(g, x, y, w, h, active, inside(x, y, w, h));
        String shown = SpotifyDraw.fit(label, w - 4);
        write(g, shown, x + (w - width(shown)) / 2f, y + (h - fontH()) / 2f + 1, text(active));
        hit(x, y, w, h, action);
    }

    private void iconPill(GuiGraphicsExtractor g, Icon icon, float x, float y, float w, float h, Runnable action) {
        pill(g, x, y, w, h, false, inside(x, y, w, h));
        icon(g, icon, x + (w - 7) / 2f, y + (h - 7) / 2f, 7, text(false));
        hit(x, y, w, h, action);
    }

    private void iconButton(GuiGraphicsExtractor g, Icon icon, float x, float y, float size, Runnable action) {
        boolean hover = inside(x - 2, y - 2, size + 4, size + 4);
        icon(g, icon, x, y, size, hover ? argb(accent(), 255) : text(false));
        hit(x - 2, y - 2, size + 4, size + 4, action);
    }

    /** An icon that stays on: in the accent colour, with a dot under it. */
    private void toggle(GuiGraphicsExtractor g, Icon icon, float x, float y, float size, boolean on, Runnable action) {
        boolean hover = inside(x - 2, y - 2, size + 4, size + 4);
        icon(g, icon, x, y, size, on ? argb(accent(), 255) : hover ? text(true) : muted());
        if (on) Shapes.rounded(g, x + size / 2 - 1, y + size + 1, x + size / 2 + 1, y + size + 3, 1, argb(accent(), 255));
        hit(x - 2, y - 2, size + 4, size + 4, action);
    }

    private void playButton(GuiGraphicsExtractor g, float x, float y, float w, float h, boolean playing) {
        boolean hover = inside(x, y, w, h);
        Shapes.rounded(g, x, y, x + w, y + h, Math.min(w, h) / 2, argb(accent(), hover ? 255 : 210));
        icon(g, playing ? Icon.PAUSE : Icon.PLAY, x + (w - 10) / 2f, y + (h - 10) / 2f, 10, argb(0xFFFFFF, 255));
        hit(x, y, w, h, state::playPause);
    }

    private void icon(GuiGraphicsExtractor g, Icon icon, float x, float y, float size, int color) {
        switch (icon) {
            case PLAY -> SpotifyDraw.play(g, x, y, size, color);
            case PAUSE -> SpotifyDraw.pause(g, x, y, size, color);
            case NEXT -> SpotifyDraw.next(g, x, y, size, color);
            case PREVIOUS -> SpotifyDraw.previous(g, x, y, size, color);
            case BACK -> SpotifyDraw.back(g, x, y, size, color);
            case SHUFFLE -> SpotifyDraw.shuffle(g, x, y, size, color);
            case REPEAT -> SpotifyDraw.repeat(g, x, y, size, color);
            case VOLUME -> SpotifyDraw.volume(g, x, y, size, color);
            case PLUS -> SpotifyDraw.plus(g, x, y, size, color);
            case SEARCH -> SpotifyDraw.search(g, x, y, size, color);
        }
    }

    /** A thin track, filled in the accent colour, with a knob at the end of the fill. */
    private void bar(GuiGraphicsExtractor g, float x, float y, float w, float h, float fill, boolean hover) {
        float level = x + w * clamp01(fill);
        RenderUtil.rect(g, x, y, x + w, y + h, argb(0xFFFFFF, 50));
        RenderUtil.rect(g, x, y, level, y + h, argb(accent(), 255));

        float knob = hover ? h + 4 : h + 2;
        float middle = y + h / 2;
        Shapes.rounded(g, level - knob / 2, middle - knob / 2, level + knob / 2, middle + knob / 2, knob / 2, argb(hover ? 0xFFFFFF : accent(), 255));
    }

    private void volume(GuiGraphicsExtractor g, float x, float y, float w, int value) {
        Rect track = new Rect(x, y, w, 14);
        if (volumeDrag != null) volumeDrag = track;
        int shown = volumeDrag != null ? volumeAt(mouseX, track) : value;
        boolean hover = inside(x, y, w, 14);
        bar(g, x, y + 5.5f, w, 3, shown / 100f, hover || volumeDrag != null);
        hit(x, y, w, 14, () -> volumeDrag = track);
    }

    private static int volumeAt(double mx, Rect track) {
        return Math.round(clamp01((float) ((mx - track.x()) / track.w())) * 100);
    }

    /** The text starts {@code pad} from the left, which leaves room for an icon. */
    private void field(GuiGraphicsExtractor g, TextField field, float x, float y, float w, float h, float pad, String placeholder) {
        boolean active = focused == field;
        RenderUtil.rect(g, x, y, x + w, y + h, argb(0x000000, 170));
        outline(g, x, y, w, h, active ? argb(accent(), 255) : argb(0x808080, 200));

        float ty = y + (h - fontH()) / 2f + 1;
        float inner = w - pad - 4;
        String value = field.text();
        while (!value.isEmpty() && width(value + "_") > inner) value = value.substring(1);
        if (value.isEmpty() && !active) {
            scroll(g, placeholder, x + pad, ty, inner, muted(), true);
        } else {
            boolean blink = active && System.currentTimeMillis() / 500 % 2 == 0;
            write(g, value + (blink ? "_" : ""), x + pad, ty, text(false));
        }
        hit(x, y, w, h, () -> focused = field);
    }

    private void message(GuiGraphicsExtractor g, float x, float y, float w) {
        String text = state.message(System.currentTimeMillis());
        if (text.isEmpty()) return;
        scroll(g, text, x, y, w, state.messageIsError() ? argb(0xFF5555, 255) : argb(accent(), 255), true);
    }

    /** The message over the top of the card, just under its header. */
    private void banner(GuiGraphicsExtractor g, Rect c, long now) {
        String text = state.message(now);
        if (text.isEmpty()) return;
        float y = c.y() + GUI.INSTANCE.rowHeight() + 3;
        Shapes.rounded(g, c.x() + 4, y, c.right() - 4, y + 14, 3, argb(state.messageIsError() ? 0xC0392B : accent(), 230));
        scrollCentered(g, text, c.x() + c.w() / 2, y + 3, c.w() - 16, argb(0xFFFFFF, 255), true);
    }

    private void clickAt(float x, float y, float w, float h, Click click) {
        if (clip != null) {
            float x2 = Math.min(x + w, clip.right());
            float y2 = Math.min(y + h, clip.bottom());
            x = Math.max(x, clip.x());
            y = Math.max(y, clip.y());
            if (x2 <= x || y2 <= y) return;
            w = x2 - x;
            h = y2 - y;
        }
        hits.add(new Hit(x, y, w, h, click));
    }

    private void hit(float x, float y, float w, float h, Runnable action) {
        clickAt(x, y, w, h, (cx, cy) -> action.run());
    }

    private boolean inside(float x, float y, float w, float h) {
        if (clip != null && !clip.contains(mouseX, mouseY)) return false;
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private void write(GuiGraphicsExtractor g, String s, float x, float y, int color) {
        Manager.FONT.draw(g, s, x, y, color, true);
    }

    private void centered(GuiGraphicsExtractor g, String s, float middle, float y, int color) {
        write(g, s, middle - width(s) / 2f, y, color);
    }

    /** {@code s} in {@code w} from {@code x}: too long, it scrolls while {@code moving}, otherwise it is cut with "...". */
    private void scroll(GuiGraphicsExtractor g, String s, float x, float y, float w, int color, boolean moving) {
        Marquee.draw(g, s, x, y, w, moving, (t, dx) -> write(g, t, dx, y, color));
    }

    private void scrollCentered(GuiGraphicsExtractor g, String s, float middle, float y, float w, int color, boolean moving) {
        Marquee.centered(g, s, middle, y, w, moving, (t, dx) -> write(g, t, dx, y, color));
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

    /** {@code rgb} at {@code a}, faded with the GUI. */
    private int argb(int rgb, int a) {
        return Math.round(a * alpha / 255f) << 24 | (rgb & 0xFFFFFF);
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    // ---- input (page coordinates) ----

    public void mouseClicked(double x, double y, int button) {
        focused = null;
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (!hit.contains(x, y)) continue;
            hit.click().at(x, y);
            return;
        }
    }

    public void mouseReleased(double x) {
        if (volumeDrag == null) return;
        state.volume(volumeAt(x, volumeDrag));
        volumeDrag = null;
    }

    public void mouseScrolled(double x, double y, double amount) {
        for (ScrollArea area : scrollAreas) {
            if (!area.rect().contains(x, y)) continue;
            scroll.merge(area.key(), (float) (-amount * SCROLL_STEP), Float::sum);
            return;
        }
    }

    /** True when a text field took the key. */
    public boolean keyPressed(int key, boolean ctrl) {
        if (focused == null) return false;
        switch (key) {
            case InputConstants.KEY_ESCAPE -> focused = null;
            case InputConstants.KEY_BACKSPACE -> focused.backspace();
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> submit();
            case InputConstants.KEY_V -> {
                if (ctrl) focused.paste(MC.keyboardHandler.getClipboard());
            }
            default -> {
            }
        }
        return true;
    }

    public void charTyped(char c) {
        if (focused != null) focused.type(c);
    }

    /** A text field has the keyboard. */
    public boolean typing() {
        return focused != null;
    }

    private void submit() {
        if (focused == clientIdField) {
            saveClientId();
            return;
        }
        String query = searchField.text().trim();
        if (query.isEmpty()) return;
        state.search(query);
        scroll.put("search", 0f);
        if (tabs) tab = Tab.Search;
    }

    private void saveClientId() {
        String id = clientIdField.text().trim();
        if (id.isEmpty()) return;
        Spotify.INSTANCE.clientId.set(id);
        focused = null;
    }
}

package vanita.client.impl.gui.seedmap;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.TextField;
import vanita.client.impl.gui.spotify.SpotifyDraw;
import vanita.client.impl.gui.spotify.SpotifyLayout.Rect;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.managers.WaypointManager;
import vanita.client.impl.management.waypoints.Waypoint;
import vanita.client.impl.modules.categories.client.SeedMap;
import vanita.client.impl.modules.categories.render.Waypoints;
import vanita.client.impl.seedmap.Coords;
import vanita.client.impl.seedmap.Dim;
import vanita.client.impl.seedmap.DimWorld;
import vanita.client.impl.seedmap.Found;
import vanita.client.impl.seedmap.MapView;
import vanita.client.impl.seedmap.SeedMapSession;
import vanita.client.impl.seedmap.SeedParser;
import vanita.client.impl.seedmap.SeedStore;
import vanita.client.impl.seedmap.SeedWorld;
import vanita.client.impl.seedmap.StructureScan;
import vanita.client.impl.seedmap.StructureType;
import vanita.client.impl.seedmap.TilePainter;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.util.render.RenderUtil;
import vanita.client.impl.util.render.Shapes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The SeedMap page of the ClickGUI: the world drawn from its seed (biomes, relief, slime chunks, grid, structures),
 * the player, and the search tools. Everything it shows comes from {@link SeedMapSession}; asking is cheap, and
 * nothing is asked while the page is hidden.
 */
public final class SeedMapPage {

    private static final int MARGIN_X = 22;
    private static final int MARGIN_Y = 8;
    private static final int PANEL_W = 150;
    private static final int PAD = 5;
    private static final int GAP = 3;
    private static final int ROW_H = 14;
    private static final int LIST_ROW = 13;
    private static final int BAR_H = 13;
    private static final int PICKER_W = 130;
    private static final float SCROLL_STEP = 20;
    /** Past this many cells a structure set is too dense to draw at this zoom. */
    private static final int MAX_CELLS = 25000;
    private static final long NOTICE_MS = 2000;
    /** The height of a waypoint set from the map where the terrain height is not known. */
    private static final double WAYPOINT_Y = 64;
    /** The player marker, pointing up in a 0..1 box. */
    private static final double[] ARROW = {0.5, 0.06, 0.88, 0.92, 0.12, 0.92};

    private enum Picker { TYPE, BIOME }

    private record IconHit(Found found, float x, float y, float half) {
        boolean contains(double px, double py) {
            return Math.abs(px - x) <= half && Math.abs(py - y) <= half;
        }
    }

    private record PinHit(Waypoint waypoint, float x, float y) {
        boolean contains(double px, double py) {
            return Math.abs(px - x) <= PIN + 2 && Math.abs(py - y) <= PIN + 2;
        }
    }

    /** Half the size of a waypoint pin. */
    private static final float PIN = 4;

    private final SeedMapSession session = SeedMapSession.get();
    private final SeedMapUi ui = new SeedMapUi();
    private final MapView view = new MapView();
    private final TextField seedField = new TextField(40);
    private final TextField gotoField = new TextField(40);
    private final List<IconHit> iconHits = new ArrayList<>();
    private final List<PinHit> pinHits = new ArrayList<>();
    private final Map<StructureType, ItemStack> icons = new EnumMap<>(StructureType.class);

    private Dim dim = Dim.OVERWORLD;
    private boolean dimChosen;
    private boolean follow = true;
    private boolean panelOpen = true;
    private StructureType nearestType = StructureType.VILLAGE;
    private String biome = "plains";
    private Picker picker;
    private float pickerScroll;
    private float structureScroll;
    private float resultScroll;
    private Rect area;
    private Rect pickerArea;
    private Rect structuresArea;
    private Rect resultsArea;
    private Found selected;
    /** The waypoint whose card is open, or null; never at the same time as {@link #selected}. */
    private Waypoint pinned;
    /** A searched point to mark: {x, z}, or null. */
    private int[] highlight;
    private boolean dragging;
    private boolean moved;
    private double downX;
    private double downY;
    private double lastX;
    private double lastY;
    private String notice = "";
    private long noticeAt;
    private int mouseX;
    private int mouseY;
    /** What the last frame saw: a new seed or a portal resets what belongs to the old map. */
    private Long lastSeed;
    private Dim lastHere;

    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, int alpha) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        ui.begin(mouseX, mouseY, alpha);
        iconHits.clear();
        pinHits.clear();
        pickerArea = structuresArea = resultsArea = null;
        area = new Rect(MARGIN_X, MARGIN_Y, g.guiWidth() - 2 * MARGIN_X, g.guiHeight() - 2 * MARGIN_Y);
        ui.card(g, area.x(), area.y(), area.w(), area.h());

        Long seed = session.seed();
        if (!Objects.equals(seed, lastSeed)) {
            lastSeed = seed;
            resetForSeed();
        }
        Dim here = playerDim();
        if (!dimChosen && here != null) {
            dim = here;
            dimChosen = true;
        }
        if (here != lastHere) {
            lastHere = here;
            if (follow && here != null) switchDim(here);
        }
        boolean playerHere = MC.player != null && here == dim;
        if (playerHere && follow) view.center(MC.player.getX(), MC.player.getZ());
        if (dragging) dragTo(mouseX, mouseY);

        SeedWorld world = session.world();
        DimWorld d = world == null ? null : session.dim(dim);
        if (d != null) {
            g.enableScissor(Math.round(area.x()), Math.round(area.y()), Math.round(area.right()), Math.round(area.bottom()));
            drawTiles(g, d);
            drawGrid(g);
            drawStructures(g, d);
            drawWaypoints(g);
            if (playerHere) drawPlayer(g);
            g.disableScissor();
        } else {
            String why;
            if (seed == null) why = MC.getCurrentServer() != null && !session.singleplayer() ? "Type this server's seed in the panel" : "Join a world to see its map";
            else if (world == null) why = session.status();
            else if (session.dimFailed(dim)) why = "Could not build the " + dim.label + " (see log)";
            else why = "Generating the " + dim.label + "...";
            float middle = area.x() + (panelOpen ? PANEL_W : 0) + (area.w() - (panelOpen ? PANEL_W : 0)) / 2f;
            ui.centered(g, why, middle, area.y() + area.h() / 2f, ui.muted());
        }
        drawBar(g, d);
        drawMapButtons(g);
        drawPanel(g, d);
        if (selected != null && d != null) drawSelected(g, d);
        if (pinned != null && d != null) drawPinned(g);
        if (picker != null) drawPicker(g, d);
        ui.end();
    }

    /** A new seed (or none): what was picked on the old map means nothing on the new one. */
    private void resetForSeed() {
        selected = null;
        pinned = null;
        highlight = null;
        picker = null;
        dimChosen = false;
        follow = true;
        pickerScroll = structureScroll = resultScroll = 0;
    }

    /** The GUI moved to another page: let go of the keyboard and any drag. */
    public void leave() {
        ui.focus(null);
        dragging = false;
        picker = null;
    }

    // ---- map ----

    private float midX() {
        return area.x() + area.w() / 2f;
    }

    private float midY() {
        return area.y() + area.h() / 2f;
    }

    private static TilePainter.Layers layers() {
        return new TilePainter.Layers(SeedMap.INSTANCE.relief.get(), SeedMap.INSTANCE.slime.get());
    }

    private void drawTiles(GuiGraphicsExtractor g, DimWorld d) {
        int level = view.level();
        long tileBlocks = (long) MapView.TILE << level;
        float size = (float) (tileBlocks / view.blocksPerPixel());
        MapView.TileRange range = view.tiles(area.w(), area.h());
        TilePainter.Layers layers = layers();
        int color = ui.argb(0xFFFFFF, Math.round(255 * SeedMap.INSTANCE.opacity.getFloat()));
        double cx = view.centerX() / tileBlocks - 0.5;
        double cz = view.centerZ() / tileBlocks - 0.5;
        List<int[]> order = new ArrayList<>();
        for (int tz = range.z0(); tz <= range.z1(); tz++)
            for (int tx = range.x0(); tx <= range.x1(); tx++) order.add(new int[]{tx, tz});
        // Closest first: the session takes a few jobs at a time.
        order.sort(Comparator.comparingDouble(t -> (t[0] - cx) * (t[0] - cx) + (t[1] - cz) * (t[1] - cz)));
        for (int[] t : order) {
            float sx = (float) view.screenX((double) t[0] * tileBlocks, midX());
            float sy = (float) view.screenY((double) t[1] * tileBlocks, midY());
            Identifier id = session.tile(d, level, t[0], t[1], layers);
            if (id != null) {
                blit(g, id, sx, sy, size, 0, 0, MapView.TILE, color);
            } else if (level < MapView.MAX_ZOOM) {
                // The tile one zoom out, stretched, until this one is painted.
                int px = Math.floorDiv(t[0], 2);
                int pz = Math.floorDiv(t[1], 2);
                Identifier parent = session.cachedTile(d.dim(), level + 1, px, pz, layers);
                int half = MapView.TILE / 2;
                if (parent != null) blit(g, parent, sx, sy, size, (t[0] - 2 * px) * half, (t[1] - 2 * pz) * half, half, color);
            }
        }
    }

    /** Draws the {@code region}-pixel square at ({@code u}, {@code v}) of a tile texture as a {@code size} square. */
    private static void blit(GuiGraphicsExtractor g, Identifier id, float x, float y, float size, int u, int v, int region, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(size / region, size / region);
        g.blit(RenderPipelines.GUI_TEXTURED, id, 0, 0, u, v, region, region, region, region, MapView.TILE, MapView.TILE, color);
        g.pose().popMatrix();
    }

    private void drawGrid(GuiGraphicsExtractor g) {
        if (!SeedMap.INSTANCE.grid.get()) return;
        double bpp = view.blocksPerPixel();
        if (bpp <= 2) lines(g, 16, ui.argb(0x000000, 45));
        if (bpp <= 16) lines(g, 512, ui.argb(0x000000, 100));
    }

    private void lines(GuiGraphicsExtractor g, int every, int color) {
        long x0 = Math.floorDiv((long) Math.floor(view.worldX(area.x(), midX())), every) * every;
        for (long wx = x0; ; wx += every) {
            double sx = view.screenX(wx, midX());
            if (sx > area.right()) break;
            if (sx >= area.x()) RenderUtil.rect(g, sx, area.y(), sx + 1, area.bottom(), color);
        }
        long z0 = Math.floorDiv((long) Math.floor(view.worldZ(area.y(), midY())), every) * every;
        for (long wz = z0; ; wz += every) {
            double sy = view.screenY(wz, midY());
            if (sy > area.bottom()) break;
            if (sy >= area.y()) RenderUtil.rect(g, area.x(), sy, area.right(), sy + 1, color);
        }
    }

    private static boolean visible(StructureType type, SeedStore store, double bpp) {
        return type != null && store.shown(type) && bpp <= type.maxZoom;
    }

    private void drawStructures(GuiGraphicsExtractor g, DimWorld d) {
        double bpp = view.blocksPerPixel();
        double x0 = view.worldX(area.x(), midX());
        double x1 = view.worldX(area.right(), midX());
        double z0 = view.worldZ(area.y(), midY());
        double z1 = view.worldZ(area.bottom(), midY());
        SeedStore store = session.store();
        StructureScan scan = session.scan(d);
        List<Found> shown = new ArrayList<>();
        for (DimWorld.SetInfo set : d.sets()) {
            if (set.types().stream().noneMatch(t -> visible(t, store, bpp))) continue;
            if (StructureScan.count(set, x0, z0, x1, z1) > MAX_CELLS) continue;
            for (StructureScan.Cell cell : StructureScan.cells(set, x0, z0, x1, z1)) {
                List<Found> found = session.cell(scan, cell);
                if (found == null) continue;
                for (Found f : found) if (visible(f.type(), store, bpp)) shown.add(f);
            }
        }
        for (Found f : session.fixed(d)) if (visible(f.type(), store, bpp)) shown.add(f);
        int size = SeedMap.INSTANCE.iconSize.getInt();
        for (Found f : shown) {
            float sx = (float) view.screenX(f.x(), midX());
            float sy = (float) view.screenY(f.z(), midY());
            if (sx < area.x() - size || sx > area.right() + size || sy < area.y() - size || sy > area.bottom() + size) continue;
            boolean marked = f.equals(selected) || highlight != null && highlight[0] == f.x() && highlight[1] == f.z();
            drawIcon(g, f.type(), sx, sy, size, marked);
            iconHits.add(new IconHit(f, sx, sy, size / 2f + 2));
        }
        if (highlight != null) {
            float hx = (float) view.screenX(highlight[0], midX());
            float hy = (float) view.screenY(highlight[1], midY());
            ui.outline(g, hx - 6, hy - 6, 12, 12, ui.argb(ui.accent(), 255));
        }
    }

    /** This server's visible waypoints, as pins with their names, in the module's color. */
    private void drawWaypoints(GuiGraphicsExtractor g) {
        if (!SeedMap.INSTANCE.waypoints.get()) return;
        String in = dimName(dim);
        int color = Waypoints.INSTANCE == null ? ui.argb(ui.accent(), 255) : Waypoints.INSTANCE.color.get().getRGB() | 0xFF000000;
        for (Waypoint w : Manager.WAYPOINT.here()) {
            if (!w.visible()) continue;
            double[] p = w.at(in);
            if (p == null) continue;
            float sx = (float) view.screenX(p[0], midX());
            float sy = (float) view.screenY(p[2], midY());
            if (!area.contains(sx, sy)) continue;
            boolean marked = w.equals(pinned);
            Shapes.rounded(g, sx - PIN - 1, sy - PIN - 1, sx + PIN + 1, sy + PIN + 1, PIN + 1, marked ? ui.argb(ui.accent(), 255) : ui.argb(0x000000, 170));
            Shapes.rounded(g, sx - PIN + 1, sy - PIN + 1, sx + PIN - 1, sy + PIN - 1, PIN - 1, color);
            ui.write(g, w.name(), sx + PIN + 3, sy - SeedMapUi.fontH() / 2f, ui.text(true));
            pinHits.add(new PinHit(w, sx, sy));
        }
    }

    private static String dimName(Dim dim) {
        return dim.name().toLowerCase(Locale.ROOT);
    }

    private void drawIcon(GuiGraphicsExtractor g, StructureType type, float cx, float cy, int size, boolean marked) {
        float half = size / 2f + 2;
        Shapes.rounded(g, cx - half, cy - half, cx + half, cy + half, 3, marked ? ui.argb(ui.accent(), 230) : ui.argb(0x000000, 150));
        item(g, type, cx - size / 2f, cy - size / 2f, size);
    }

    private void item(GuiGraphicsExtractor g, StructureType type, float x, float y, float size) {
        // On the title screen items have no components yet, and an ItemStack can't be made until a world is joined.
        if (!type.icon().builtInRegistryHolder().areComponentsBound()) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(size / 16f, size / 16f);
        g.item(icons.computeIfAbsent(type, t -> new ItemStack(t.icon())), 0, 0);
        g.pose().popMatrix();
    }

    private void drawPlayer(GuiGraphicsExtractor g) {
        float sx = (float) view.screenX(MC.player.getX(), midX());
        float sy = (float) view.screenY(MC.player.getZ(), midY());
        g.pose().pushMatrix();
        g.pose().translate(sx, sy);
        // Yaw 0 faces south (down the map); the marker is drawn pointing north.
        g.pose().rotate((float) Math.toRadians(MC.player.getYRot() + 180));
        Shapes.mask(g, "seedmap_player", -5, -5, 10, 10, (u, v) -> SpotifyDraw.grown(u, v, 0.06, ARROW), ui.argb(ui.accent(), 255));
        g.pose().popMatrix();
    }

    private void drawBar(GuiGraphicsExtractor g, DimWorld d) {
        float x = area.x() + (panelOpen ? PANEL_W : 0);
        float y = area.bottom() - BAR_H;
        RenderUtil.rect(g, x, y, area.right(), area.bottom(), ui.argb(0x000000, 140));
        String status = status();
        int statusW = SeedMapUi.width(status);
        ui.write(g, status, area.right() - statusW - 4, y + 3, ui.muted());
        float room = area.right() - statusW - 12 - x;
        if (System.currentTimeMillis() - noticeAt < NOTICE_MS) {
            ui.scroll(g, notice, x + 4, y + 3, room, ui.argb(ui.accent(), 255), true);
        } else if (d != null && area.contains(mouseX, mouseY) && !overPanel(mouseX)) {
            int wx = (int) Math.floor(view.worldX(mouseX, midX()));
            int wz = (int) Math.floor(view.worldZ(mouseY, midY()));
            String info = "X " + wx + "  Z " + wz + "  " + SeedMapSession.biomeName(DimWorld.path(d.biome(wx, wz)))
                    + "  Chunk " + (wx >> 4) + ", " + (wz >> 4) + other(wx, wz);
            ui.scroll(g, info, x + 4, y + 3, room, ui.text(false), true);
        }
    }

    /** The same spot in the linked dimension. */
    private String other(int wx, int wz) {
        return switch (dim) {
            case OVERWORLD -> "  Nether " + Math.floorDiv(wx, 8) + ", " + Math.floorDiv(wz, 8);
            case NETHER -> "  Overworld " + wx * 8 + ", " + wz * 8;
            case END -> "";
        };
    }

    private String status() {
        String status = session.status();
        if (status.isEmpty()) {
            int jobs = session.pendingJobs();
            status = jobs > 0 ? "Generating " + jobs + " tiles" : "";
        }
        if (!session.singleplayer() && session.seed() != null) status = status.isEmpty() ? "Generated as 1.21.11" : status + " | Generated as 1.21.11";
        return status;
    }

    private void drawMapButtons(GuiGraphicsExtractor g) {
        float x = area.right() - 4 - 18;
        float y = area.y() + 4;
        ui.button(g, x, y, 18, ROW_H, "+", false, () -> zoom(1));
        ui.button(g, x - 21, y, 18, ROW_H, "-", false, () -> zoom(-1));
        ui.button(g, x - 21 - 45, y, 42, ROW_H, "Follow", follow, () -> follow = !follow);
    }

    private void zoom(int steps) {
        view.zoomAt(steps, midX(), midY(), midX(), midY());
    }

    private void drawSelected(GuiGraphicsExtractor g, DimWorld d) {
        Found f = selected;
        String title = f.type().label + (f.extra() > 0 ? " - " + SeedMapSession.label(f) : "");
        String where = "X " + f.x() + "  Z " + f.z() + (f.type() == StructureType.SPAWN ? " (approximate)" : "");
        float x = card(g, title, where, f.x(), f.z(), 40 + GAP + 70);
        float y = cardY;
        ui.button(g, x + 5, y, 40, ROW_H, "Copy", false, () -> copy(f.x() + " " + f.z()));
        ui.button(g, x + 5 + 40 + GAP, y, 70, ROW_H, "Set Waypoint", false, () -> setWaypoint(f, d));
    }

    private void drawPinned(GuiGraphicsExtractor g) {
        Waypoint w = pinned;
        double[] p = w.at(dimName(dim));
        // Gone, hidden or renamed with the command since it was clicked.
        if (p == null || !Manager.WAYPOINT.here().contains(w) || !w.visible()) {
            pinned = null;
            return;
        }
        String where = String.format(Locale.US, "X %.1f  Y %.1f  Z %.1f", w.x(), w.y(), w.z())
                + (w.dimension().equals(dimName(dim)) ? "" : " (" + w.dimension() + ")");
        float x = card(g, w.name(), where, p[0], p[2], 40 + GAP + 40);
        float y = cardY;
        ui.button(g, x + 5, y, 40, ROW_H, "Copy", false, () -> copy(String.format(Locale.US, "%.0f %.0f %.0f", w.x(), w.y(), w.z())));
        ui.button(g, x + 5 + 40 + GAP, y, 40, ROW_H, "Delete", false, () -> {
            Manager.WAYPOINT.remove(w.name(), w.server());
            pinned = null;
            say("Waypoint " + w.name() + " deleted");
        });
    }

    /** The y of the button row of the card {@link #card} drew last. */
    private float cardY;

    /** A card beside the map point ({@code wx}, {@code wz}) with two lines of text; returns its x and sets {@link #cardY}. */
    private float card(GuiGraphicsExtractor g, String title, String where, double wx, double wz, float buttonsW) {
        float w = Math.max(Math.max(SeedMapUi.width(title), SeedMapUi.width(where)), buttonsW) + 10;
        float h = 2 * (SeedMapUi.fontH() + 3) + ROW_H + 8;
        float sx = (float) view.screenX(wx, midX());
        float sy = (float) view.screenY(wz, midY());
        float x = Math.min(sx + 10, area.right() - w - 4);
        float y = Math.max(area.y() + 4, Math.min(sy - h / 2, area.bottom() - BAR_H - h - 4));
        ui.hit(x, y, w, h, () -> {
        });
        ui.card(g, x, y, w, h);
        ui.write(g, title, x + 5, y + 4, ui.text(true));
        ui.write(g, where, x + 5, y + 4 + SeedMapUi.fontH() + 3, ui.muted());
        cardY = y + h - ROW_H - 4;
        return x;
    }

    /** A waypoint at the structure, named after it with the next free number, on the server being played. */
    private void setWaypoint(Found f, DimWorld d) {
        if (MC.level == null) {
            say("Join a world first");
            return;
        }
        double y = WAYPOINT_Y;
        if (dim == Dim.OVERWORLD) {
            double surface = d.surface(f.x(), f.z());
            if (Double.isFinite(surface)) y = Math.max(dim.minY, Math.min(dim.minY + dim.height, Math.round(surface)));
        }
        String name = Manager.WAYPOINT.nextName(f.type().label);
        Manager.WAYPOINT.add(new Waypoint(name, f.x(), y, f.z(), dimName(dim), WaypointManager.server()));
        say("Waypoint " + name + " set");
    }

    // ---- panel ----

    private boolean overPanel(double x) {
        return panelOpen && x < area.x() + PANEL_W;
    }

    private void drawPanel(GuiGraphicsExtractor g, DimWorld d) {
        float x = area.x();
        float y = area.y();
        if (!panelOpen) {
            ui.button(g, x + 4, y + 4, 14, ROW_H, ">", false, () -> panelOpen = true);
            return;
        }
        float h = area.h();
        ui.hit(x, y, PANEL_W, h, () -> {
        });
        RenderUtil.rect(g, x, y, x + PANEL_W, y + h, ui.argb(0x000000, 150));
        float ix = x + PAD;
        float iw = PANEL_W - 2 * PAD;
        float cy = y + PAD;
        ui.write(g, "SeedMap", ix, cy + 3, ui.text(true));
        ui.button(g, x + PANEL_W - PAD - 14, cy, 14, ROW_H, "<", false, () -> panelOpen = false);
        cy += ROW_H + GAP;
        cy = drawSeed(g, ix, cy, iw);

        float third = (iw - 2 * GAP) / 3f;
        Dim[] dims = Dim.values();
        for (int i = 0; i < dims.length; i++) {
            Dim option = dims[i];
            ui.button(g, ix + i * (third + GAP), cy, third, ROW_H, option.label, dim == option, () -> switchDim(option));
        }
        cy += ROW_H + GAP;
        toggle(g, ix, cy, third, "Relief", SeedMap.INSTANCE.relief);
        toggle(g, ix + third + GAP, cy, third, "Slime", SeedMap.INSTANCE.slime);
        toggle(g, ix + 2 * (third + GAP), cy, third, "Grid", SeedMap.INSTANCE.grid);
        cy += ROW_H + 2 * GAP;

        cy = drawTools(g, d, ix, cy, iw);

        float bottom = y + h - PAD;
        boolean hasResults = session.results() != null;
        float listH = hasResults ? (bottom - cy - GAP) * 0.5f : bottom - cy;
        cy = drawStructureList(g, ix, cy, iw, listH);
        if (hasResults) drawResults(g, ix, cy + GAP, iw, bottom - cy - GAP);
    }

    private void toggle(GuiGraphicsExtractor g, float x, float y, float w, String label, BooleanSetting setting) {
        ui.button(g, x, y, w, ROW_H, label, setting.get(), () -> setting.setValue(!setting.get()));
    }

    private float drawSeed(GuiGraphicsExtractor g, float x, float y, float w) {
        Long seed = session.seed();
        if (session.singleplayer()) {
            ui.scroll(g, seed == null ? "Seed: -" : "Seed: " + seed, x, y + 3, w - 40, ui.text(false), true);
            if (seed != null) ui.button(g, x + w - 36, y, 36, ROW_H, "Copy", false, () -> copy(Long.toString(seed)));
        } else if (MC.getCurrentServer() == null) {
            ui.scroll(g, "Join a world first", x, y + 3, w, ui.muted(), true);
        } else {
            ui.field(g, seedField, x, y, w - 34, ROW_H, seed == null ? "Server seed" : Long.toString(seed));
            ui.button(g, x + w - 31, y, 31, ROW_H, "Set", false, this::submitSeed);
        }
        return y + ROW_H + GAP;
    }

    private float drawTools(GuiGraphicsExtractor g, DimWorld d, float x, float y, float w) {
        ui.write(g, "Tools", x, y + 1, ui.muted());
        y += SeedMapUi.fontH() + GAP;
        List<StructureType> types = typesOf(dim);
        if (!nearestType.in(dim)) nearestType = types.get(0);
        ui.button(g, x, y, w - 34, ROW_H, nearestType.label, picker == Picker.TYPE, () -> openPicker(Picker.TYPE));
        ui.button(g, x + w - 31, y, 31, ROW_H, "Find", false, () -> {
            double[] from = from();
            session.nearest(nearestType, dim, from[0], from[1]);
        });
        y += ROW_H + GAP;
        if (d != null) {
            List<String> biomes = d.biomePaths();
            if (!biomes.contains(biome) && !biomes.isEmpty()) biome = biomes.get(0);
        }
        ui.button(g, x, y, w - 34, ROW_H, SeedMapSession.biomeName(biome), picker == Picker.BIOME, () -> {
            if (d != null) openPicker(Picker.BIOME);
        });
        ui.button(g, x + w - 31, y, 31, ROW_H, "Find", false, () -> {
            double[] from = from();
            session.nearestBiome(biome, dim, (int) Math.floor(from[0]), (int) Math.floor(from[1]));
        });
        y += ROW_H + GAP;
        if (dim == Dim.OVERWORLD) {
            ui.button(g, x, y, w, ROW_H, "Strongholds", false, () -> {
                double[] from = from();
                session.strongholds(from[0], from[1]);
            });
            y += ROW_H + GAP;
        }
        ui.field(g, gotoField, x, y, w - 34, ROW_H, "Go to: X Z");
        ui.button(g, x + w - 31, y, 31, ROW_H, "Go", false, this::submitGoto);
        return y + ROW_H + 2 * GAP;
    }

    private float drawStructureList(GuiGraphicsExtractor g, float x, float y, float w, float h) {
        SeedStore store = session.store();
        ui.write(g, "Structures", x, y + 3, ui.muted());
        ui.button(g, x + w - 62, y, 30, ROW_H, "All", false, () -> store.showAll(true));
        ui.button(g, x + w - 30, y, 30, ROW_H, "None", false, () -> store.showAll(false));
        float top = y + ROW_H + GAP;
        Rect box = new Rect(x, top, w, Math.max(0, y + h - top));
        structuresArea = box;
        List<StructureType> types = typesOf(dim);
        // Row 0 is the waypoints, then one row per structure type.
        structureScroll = Math.max(0, Math.min(structureScroll, (types.size() + 1) * LIST_ROW - box.h()));
        g.enableScissor(Math.round(box.x()), Math.round(box.y()), Math.round(box.right()), Math.round(box.bottom()));
        ui.clip(box);
        float wy = top - structureScroll;
        if (wy + LIST_ROW >= box.y() && wy <= box.bottom()) {
            BooleanSetting setting = SeedMap.INSTANCE.waypoints;
            boolean on = setting.get();
            ui.row(g, x, wy, w, LIST_ROW, false, () -> setting.setValue(!on));
            ui.outline(g, x + 2, wy + 3, 7, 7, ui.argb(ui.accent(), 220));
            if (on) RenderUtil.rect(g, x + 4, wy + 5, x + 7, wy + 8, ui.argb(ui.accent(), 255));
            int color = Waypoints.INSTANCE == null ? ui.argb(ui.accent(), 255) : Waypoints.INSTANCE.color.get().getRGB() | 0xFF000000;
            Shapes.rounded(g, x + 15, wy + 3.5f, x + 22, wy + 10.5f, 3.5f, color);
            ui.write(g, "Waypoints", x + 27, wy + 3, on ? ui.text(false) : ui.muted());
        }
        for (int i = 0; i < types.size(); i++) {
            StructureType type = types.get(i);
            float ry = top + (i + 1) * LIST_ROW - structureScroll;
            if (ry + LIST_ROW < box.y() || ry > box.bottom()) continue;
            boolean on = store.shown(type);
            ui.row(g, x, ry, w, LIST_ROW, false, () -> store.shown(type, !on));
            ui.outline(g, x + 2, ry + 3, 7, 7, ui.argb(ui.accent(), 220));
            if (on) RenderUtil.rect(g, x + 4, ry + 5, x + 7, ry + 8, ui.argb(ui.accent(), 255));
            item(g, type, x + 13, ry + 1.5f, 10);
            ui.scroll(g, type.label, x + 27, ry + 3, w - 28, on ? ui.text(false) : ui.muted(), ui.inside(x, ry, w, LIST_ROW));
        }
        ui.clip(null);
        g.disableScissor();
        return box.bottom();
    }

    private void drawResults(GuiGraphicsExtractor g, float x, float y, float w, float h) {
        SeedMapSession.Results results = session.results();
        if (results == null) return;
        ui.scroll(g, results.title() + (results.searching() ? "..." : ""), x, y + 3, w - 18, ui.muted(), true);
        ui.button(g, x + w - 14, y, 14, ROW_H, "x", false, session::clearResults);
        float top = y + ROW_H + GAP;
        Rect box = new Rect(x, top, w, Math.max(0, y + h - top));
        resultsArea = box;
        List<SeedMapSession.Result> rows = results.rows();
        if (!results.searching() && rows.isEmpty()) ui.write(g, "Nothing found", x + 2, top + 2, ui.muted());
        resultScroll = Math.max(0, Math.min(resultScroll, rows.size() * LIST_ROW - box.h()));
        g.enableScissor(Math.round(box.x()), Math.round(box.y()), Math.round(box.right()), Math.round(box.bottom()));
        ui.clip(box);
        for (int i = 0; i < rows.size(); i++) {
            SeedMapSession.Result row = rows.get(i);
            float ry = top + i * LIST_ROW - resultScroll;
            if (ry + LIST_ROW < box.y() || ry > box.bottom()) continue;
            boolean marked = highlight != null && highlight[0] == row.x() && highlight[1] == row.z();
            ui.row(g, x, ry, w, LIST_ROW, marked, () -> goTo(results.dim(), row.x(), row.z()));
            String where = row.x() + ", " + row.z();
            int whereW = SeedMapUi.width(where);
            ui.scroll(g, row.label(), x + 2, ry + 3, w - whereW - 8, ui.text(false), ui.inside(x, ry, w, LIST_ROW));
            ui.write(g, where, x + w - whereW - 2, ry + 3, ui.muted());
        }
        ui.clip(null);
        g.disableScissor();
    }

    private void drawPicker(GuiGraphicsExtractor g, DimWorld d) {
        List<String> options = new ArrayList<>();
        if (picker == Picker.TYPE) {
            for (StructureType type : typesOf(dim)) options.add(type.label);
        } else if (d != null) {
            for (String path : d.biomePaths()) options.add(SeedMapSession.biomeName(path));
        }
        // Anywhere else closes the list.
        ui.hit(0, 0, area.right() + MARGIN_X, area.bottom() + MARGIN_Y, () -> picker = null);
        float x = area.x() + PANEL_W + 4;
        float y = area.y() + PAD;
        float h = Math.min(options.size() * LIST_ROW, area.h() - 2 * PAD - BAR_H);
        Rect box = new Rect(x, y, PICKER_W, h);
        pickerArea = box;
        ui.card(g, x - 2, y - 2, PICKER_W + 4, h + 4);
        pickerScroll = Math.max(0, Math.min(pickerScroll, options.size() * LIST_ROW - h));
        g.enableScissor(Math.round(box.x()), Math.round(box.y()), Math.round(box.right()), Math.round(box.bottom()));
        ui.clip(box);
        for (int i = 0; i < options.size(); i++) {
            float ry = y + i * LIST_ROW - pickerScroll;
            if (ry + LIST_ROW < y || ry > box.bottom()) continue;
            int index = i;
            boolean current = picker == Picker.TYPE ? typesOf(dim).get(i) == nearestType : d.biomePaths().get(i).equals(biome);
            ui.row(g, x, ry, PICKER_W, LIST_ROW, current, () -> pick(index, d));
            ui.scroll(g, options.get(i), x + 3, ry + 3, PICKER_W - 6, ui.text(current), ui.inside(x, ry, PICKER_W, LIST_ROW));
        }
        ui.clip(null);
        g.disableScissor();
    }

    private void openPicker(Picker kind) {
        picker = picker == kind ? null : kind;
        pickerScroll = 0;
    }

    private void pick(int index, DimWorld d) {
        if (picker == Picker.TYPE) nearestType = typesOf(dim).get(index);
        else if (d != null) biome = d.biomePaths().get(index);
        picker = null;
    }

    private static List<StructureType> typesOf(Dim dim) {
        return Arrays.stream(StructureType.values()).filter(t -> t.in(dim)).toList();
    }

    // ---- actions ----

    private void switchDim(Dim to) {
        if (to == dim) return;
        double x = view.centerX();
        double z = view.centerZ();
        if (dim == Dim.OVERWORLD && to == Dim.NETHER) view.center(x / 8, z / 8);
        else if (dim == Dim.NETHER && to == Dim.OVERWORLD) view.center(x * 8, z * 8);
        else if (to == Dim.END) view.center(0, 0);
        dim = to;
        dimChosen = true;
        selected = null;
        pinned = null;
        highlight = null;
        picker = null;
        follow = to == playerDim();
    }

    private void goTo(Dim in, int x, int z) {
        switchDim(in);
        view.center(x, z);
        follow = false;
        selected = null;
        pinned = null;
        highlight = new int[]{x, z};
    }

    /** Where searches start: the player, if in this dimension, else the map's middle. */
    private double[] from() {
        if (MC.player != null && playerDim() == dim) return new double[]{MC.player.getX(), MC.player.getZ()};
        return new double[]{view.centerX(), view.centerZ()};
    }

    private static Dim playerDim() {
        if (MC.level == null) return null;
        ResourceKey<Level> key = MC.level.dimension();
        if (key == Level.OVERWORLD) return Dim.OVERWORLD;
        if (key == Level.NETHER) return Dim.NETHER;
        if (key == Level.END) return Dim.END;
        return null;
    }

    private void submitSeed() {
        Long seed = SeedParser.parse(seedField.text());
        if (seed == null) {
            say("Type a seed");
            return;
        }
        session.typeSeed(seed);
        seedField.set("");
        ui.focus(null);
    }

    private void submitGoto() {
        int[] at = Coords.parse(gotoField.text());
        if (at == null) {
            say("Type X Z, or X Y Z");
            return;
        }
        goTo(dim, at[0], at[1]);
        gotoField.set("");
        ui.focus(null);
    }

    private void copy(String text) {
        MC.keyboardHandler.setClipboard(text);
        say("Copied " + text);
    }

    private void say(String text) {
        notice = text;
        noticeAt = System.currentTimeMillis();
    }

    private void dragTo(double x, double y) {
        if (!moved && Math.abs(x - downX) + Math.abs(y - downY) < 3) return;
        if (!moved) {
            moved = true;
            follow = false;
        }
        view.drag(x - lastX, y - lastY);
        lastX = x;
        lastY = y;
    }

    // ---- input (page coordinates) ----

    public void mouseClicked(double x, double y, int button) {
        ui.focus(null);
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return;
        if (ui.click(x, y)) return;
        if (area != null && area.contains(x, y)) {
            dragging = true;
            moved = false;
            downX = lastX = x;
            downY = lastY = y;
        }
    }

    public void mouseReleased(double x, double y) {
        if (!dragging) return;
        dragging = false;
        if (moved || area == null) return;
        // Pins are drawn over the structures, so they win.
        for (int i = pinHits.size() - 1; i >= 0; i--) {
            if (!pinHits.get(i).contains(x, y)) continue;
            pinned = pinHits.get(i).waypoint();
            selected = null;
            highlight = null;
            return;
        }
        for (int i = iconHits.size() - 1; i >= 0; i--) {
            if (!iconHits.get(i).contains(x, y)) continue;
            selected = iconHits.get(i).found();
            pinned = null;
            highlight = null;
            return;
        }
        selected = null;
        pinned = null;
        copy((int) Math.floor(view.worldX(x, midX())) + " " + (int) Math.floor(view.worldZ(y, midY())));
    }

    public void mouseScrolled(double x, double y, double amount) {
        float step = (float) (-amount * SCROLL_STEP);
        if (pickerArea != null && pickerArea.contains(x, y)) {
            pickerScroll += step;
            return;
        }
        if (structuresArea != null && structuresArea.contains(x, y)) {
            structureScroll += step;
            return;
        }
        if (resultsArea != null && resultsArea.contains(x, y)) {
            resultScroll += step;
            return;
        }
        if (area == null || !area.contains(x, y) || overPanel(x) || amount == 0) return;
        int steps = amount > 0 ? 1 : -1;
        if (follow && playerDim() == dim) zoom(steps);
        else view.zoomAt(steps, x, y, midX(), midY());
    }

    /** True when the page took the key (a text field has the keyboard, or a list was open). */
    public boolean keyPressed(int key, boolean ctrl) {
        TextField focused = ui.focused();
        if (focused != null) {
            switch (key) {
                case InputConstants.KEY_ESCAPE -> ui.focus(null);
                case InputConstants.KEY_BACKSPACE -> focused.backspace();
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    if (focused == seedField) submitSeed();
                    else submitGoto();
                }
                case InputConstants.KEY_V -> {
                    if (ctrl) focused.paste(MC.keyboardHandler.getClipboard());
                }
                default -> {
                }
            }
            return true;
        }
        if (picker != null && key == InputConstants.KEY_ESCAPE) {
            picker = null;
            return true;
        }
        return false;
    }

    public void charTyped(char c) {
        TextField focused = ui.focused();
        if (focused != null) focused.type(c);
    }

    /** A text field has the keyboard. */
    public boolean typing() {
        return ui.focused() != null;
    }
}

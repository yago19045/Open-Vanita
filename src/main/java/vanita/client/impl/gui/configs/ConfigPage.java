package vanita.client.impl.gui.configs;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import vanita.client.impl.gui.TextField;
import vanita.client.impl.gui.spotify.SpotifyDraw;
import vanita.client.impl.gui.spotify.SpotifyLayout.Rect;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.configs.ConfigFiles;
import vanita.client.impl.management.configs.ConfigFiles.Entry;
import vanita.client.impl.management.configs.ConfigSummary;
import vanita.client.impl.management.configs.ConfigSummary.Line;
import vanita.client.impl.management.configs.ConfigSummary.ModuleInfo;
import vanita.client.impl.management.configs.ConfigType;
import vanita.client.impl.modules.Module;
import vanita.client.impl.modules.Module.Category;
import vanita.client.impl.modules.categories.client.GUI;
import vanita.client.impl.management.configs.CommunityConfigs;
import vanita.client.impl.management.configs.CommunityConfigs.CommunityEntry;
import vanita.client.impl.util.render.Marquee;
import vanita.client.impl.util.render.RenderUtil;

import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static vanita.client.impl.util.wrapper.Wrapper.MC;
import java.util.stream.Collectors;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * The configs page of the ClickGUI: every config file by type on the left, what the selected one holds on the right,
 * and the actions along the bottom. Drawn like the Spotify page; every clickable area is recorded while drawing.
 */
public final class ConfigPage {

    private static final int FILE_ROW = 22;
    private static final int LINE_ROW = 11;
    private static final float SCROLL_STEP = 20;
    private static final long MESSAGE_MS = 3000;
    /** By {@link ConfigType} ordinal: All, Modules, Visuals, Colors, Binds. */
    private static final int[] TYPE_COLORS = {0x4FC3F7, 0xFFB74D, 0xBA68C8, 0xF06292, 0x81C784};
    private static final int RED = 0xFF5555;
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter SAVED_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault());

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

    /** One line of the summary column: a text, an optional coloured tail, swatches, and what clicking it does. */
    private record Item(String text, int color, float indent, String tail, int tailColor, List<Integer> swatches,
                        Runnable action) {
        static Item of(String text, int color) {
            return new Item(text, color, 0, null, 0, List.of(), null);
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final List<ScrollArea> scrollAreas = new ArrayList<>();
    private final Map<String, Float> scroll = new HashMap<>();
    private final TextField nameField = new TextField(64);
    private final Set<String> picked = new HashSet<>();
    private Map<String, Category> categories;
    private List<Entry> entries = List.of();
    /** The type tab; null shows every type. */
    private ConfigType filter;
    private Entry selected;
    private ConfigSummary summary;
    private boolean modulesOpen;
    /** The module whose settings show under it, or null. */
    private String expanded;
    private boolean saving;
    private boolean renaming;
    private boolean picking;
    private ConfigType saveType = ConfigType.ALL;
    /** The action waiting for a second click (overwrite or delete), or null. */
    private String armed;
    private TextField focused;
    private String message = "";
    private boolean messageError;
    private long messageAt;
    /** While a list draws: rows are clickable only inside it. */
    private Rect clip;
    private int mouseX;
    private int mouseY;
    private int alpha;

    private boolean communityMode = false;
    private final TextField searchField = new TextField(64);
    private boolean editingCommunity = false;
    private boolean publishingCommunity = false;
    private List<CommunityEntry> communityEntries = List.of();
    private CommunityEntry selectedCommunity;
    private boolean fetchingCommunity = false;

    /** Lists the files again, keeping the selection if it is still there. */
    public void refresh() {
        reset();
        entries = Manager.CONFIG.files().entries(filter);
        if (selected == null) return;
        Entry same = find(selected.type(), selected.name());
        if (same == null) {
            selected = null;
            summary = null;
        } else {
            selected = same;
            summary = ConfigSummary.read(same.path(), categories());
        }
    }

    /**
     * Drops any pending confirmation, the field focus and the save, rename and pick modes. Leaving the page calls it,
     * so a Delete armed before leaving never fires on the first click after coming back.
     */
    public void reset() {
        armed = null;
        focused = null;
        saving = false;
        renaming = false;
        picking = false;
        editingCommunity = false;
        publishingCommunity = false;
    }

    private Entry find(ConfigType type, String name) {
        for (Entry entry : entries) {
            if (entry.type() == type && entry.name().equalsIgnoreCase(name)) return entry;
        }
        return null;
    }

    /** Selects {@code type}/{@code name}, showing every type if the current tab hides it. */
    private void select(ConfigType type, String name) {
        Entry entry = find(type, name);
        if (entry == null && filter != null && filter != type) {
            filter = null;
            refresh();
            entry = find(type, name);
        }
        if (entry != null) choose(entry);
    }

    private void choose(Entry entry) {
        selected = entry;
        summary = ConfigSummary.read(entry.path(), categories());
        expanded = null;
        picking = false;
        renaming = false;
        scroll.put("summary", 0f);
    }

    private Map<String, Category> categories() {
        if (categories == null) {
            categories = new HashMap<>();
            for (Module module : Manager.MODULE.getModules()) categories.put(module.getName(), module.getCategory());
        }
        return categories;
    }

    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, int alpha) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.alpha = alpha;
        hits.clear();
        scrollAreas.clear();
        int w = g.guiWidth();
        int h = g.guiHeight();
        float cw = Math.min(470, w - 40);
        float ch = Math.min(290, h - 50);
        Rect r = new Rect((w - cw) / 2, (h - ch) / 2, cw, ch);
        card(g, r);
        drawTabs(g, r);
        float top = r.y() + 24;
        float bottom = r.bottom() - 34;
        float leftW = cw * 0.4f;
        Rect left = new Rect(r.x() + 6, top, leftW, bottom - top);
        Rect right = new Rect(left.right() + 8, top, r.right() - 6 - left.right() - 8, bottom - top);
        RenderUtil.rect(g, left.right() + 3, top, left.right() + 4, bottom, argb(0xFFFFFF, 30));
        if (communityMode) {
            drawCommunityFiles(g, left);
            drawCommunitySummary(g, right);
        } else {
            drawFiles(g, left);
            drawSummary(g, right);
        }
        drawMessage(g, r.x() + 6, r.bottom() - 31, cw - 12);
        drawBottom(g, new Rect(r.x() + 6, r.bottom() - 20, cw - 12, 14));
    }

    // ---- columns ----

    private void drawTabs(GuiGraphicsExtractor g, Rect r) {
        float commW = 68;
        float remainW = r.w() - 14 - commW;
        ConfigType[] types = ConfigType.values();
        float tabW = (remainW - types.length * 2) / (types.length + 1);
        float x = r.x() + 6;
        button(g, x, r.y() + 6, tabW, 14, "Every", !communityMode && filter == null, () -> {
            communityMode = false;
            reset();
            setFilter(null);
        });
        for (ConfigType type : types) {
            x += tabW + 2;
            button(g, x, r.y() + 6, tabW, 14, type.label(), !communityMode && filter == type, () -> {
                communityMode = false;
                reset();
                setFilter(type);
            });
        }
        x += tabW + 2;
        button(g, x, r.y() + 6, commW, 14, "Community", communityMode, () -> {
            communityMode = true;
            reset();
            fetchCommunity();
        });
    }

    private void fetchCommunity() {
        fetchingCommunity = true;
        scroll.put("community_files", 0f);
        CommunityConfigs.fetchList().thenAccept(list -> {
            if (MC != null) {
                MC.execute(() -> {
                    fetchingCommunity = false;
                    communityEntries = list;
                    if (!communityEntries.isEmpty() && selectedCommunity == null) {
                        selectedCommunity = communityEntries.get(0);
                    }
                });
            }
        });
    }

    private void drawCommunityFiles(GuiGraphicsExtractor g, Rect area) {
        field(g, searchField, area.x() + 2, area.y() + 2, area.w() - 4, 14, "Search name, author, tag...");
        Rect listArea = new Rect(area.x(), area.y() + 19, area.w(), area.h() - 19);

        if (fetchingCommunity) {
            write(g, "Loading configs...", listArea.x() + 4, listArea.y() + 6, muted());
            return;
        }

        String query = searchField.text().trim().toLowerCase(Locale.ROOT);
        List<CommunityEntry> filtered = communityEntries;
        if (!query.isEmpty()) {
            filtered = communityEntries.stream().filter(entry ->
                (entry.name() != null && entry.name().toLowerCase(Locale.ROOT).contains(query)) ||
                (entry.author() != null && entry.author().toLowerCase(Locale.ROOT).contains(query)) ||
                (entry.description() != null && entry.description().toLowerCase(Locale.ROOT).contains(query)) ||
                (entry.category() != null && entry.category().toLowerCase(Locale.ROOT).contains(query))
            ).toList();
        }

        if (filtered.isEmpty()) {
            String emptyMsg = query.isEmpty() ? "No community configs found" : "No results for '" + query + "'";
            write(g, emptyMsg, listArea.x() + 4, listArea.y() + 6, muted());
            return;
        }

        List<CommunityEntry> entriesToDraw = filtered;
        list(g, listArea, "community_files", entriesToDraw.size(), FILE_ROW, (i, x, y, w, h) -> {
            CommunityEntry entry = entriesToDraw.get(i);
            boolean chosen = selectedCommunity != null && selectedCommunity.id().equals(entry.id());
            row(g, x, y, w, h, chosen, () -> selectedCommunity = entry);
            boolean isMine = CommunityConfigs.isMyConfig(entry);
            scroll(g, entry.name(), x + 4, y + 2, w - 8, text(chosen), inside(x, y, w, h));
            String authorTag = (isMine ? "[You] " : "") + "By: " + entry.author();
            int authorColor = isMine ? argb(0x81C784, 255) : argb(accent(), 255);
            write(g, authorTag, x + 4, y + 12, authorColor);
            String downTag = "DL: " + entry.downloads();
            write(g, downTag, x + w - 4 - width(downTag), y + 12, muted());
        });
    }

    private void drawCommunitySummary(GuiGraphicsExtractor g, Rect area) {
        List<Item> lines = communityLines();
        list(g, area, "community_summary", lines.size(), LINE_ROW, (i, x, y, w, h) -> {
            Item item = lines.get(i);
            if (item.action() != null) row(g, x, y, w, h, false, item.action());
            float tx = x + 2 + item.indent();
            float avail = w - 4 - item.indent();
            String text = SpotifyDraw.fit(item.text(), avail);
            write(g, text, tx, y + 2, item.color());
            float after = tx + width(text) + 4;
            if (item.tail() != null) {
                String tail = SpotifyDraw.fit(item.tail(), x + w - 2 - after);
                write(g, tail, x + w - 2 - width(tail), y + 2, item.tailColor());
            }
        });
    }

    private List<Item> communityLines() {
        List<Item> out = new ArrayList<>();
        if (selectedCommunity == null) {
            out.add(Item.of("Select a community config to preview", muted()));
            return out;
        }
        boolean isMine = CommunityConfigs.isMyConfig(selectedCommunity);
        out.add(Item.of(selectedCommunity.name(), text(true)));
        out.add(Item.of("Author: " + selectedCommunity.author() + (isMine ? " (You)" : ""), isMine ? argb(0x81C784, 255) : argb(accent(), 255)));
        out.add(Item.of("Category: " + selectedCommunity.category(), text(false)));
        out.add(Item.of("Downloads: " + selectedCommunity.downloads(), text(false)));
        if (!selectedCommunity.description().isEmpty()) {
            out.add(Item.of("Description:", muted()));
            out.add(Item.of("  " + selectedCommunity.description(), text(false)));
        }
        out.add(Item.of("Size: " + (selectedCommunity.size() / 1024 + 1) + " KB", muted()));
        out.add(Item.of("Date: " + FILE_DATE.format(Instant.ofEpochSecond(selectedCommunity.timestamp())), muted()));
        if (isMine) {
            out.add(Item.of("", muted()));
            out.add(Item.of("[You own this config - max 3]", argb(0x81C784, 255)));
            out.add(Item.of("Use Overwrite, Edit or Delete below", muted()));
        }
        return out;
    }

    private void setFilter(ConfigType type) {
        filter = type;
        scroll.put("files", 0f);
        refresh();
    }

    private void drawFiles(GuiGraphicsExtractor g, Rect area) {
        if (entries.isEmpty()) write(g, "No configs", area.x() + 4, area.y() + 4, muted());
        String active = Manager.CONFIG.getCurrentConfig();
        list(g, area, "files", entries.size(), FILE_ROW, (i, x, y, w, h) -> {
            Entry entry = entries.get(i);
            boolean chosen = entry.equals(selected);
            row(g, x, y, w, h, chosen, () -> choose(entry));
            boolean on = entry.type() == ConfigType.ALL && entry.name().equalsIgnoreCase(active);
            scroll(g, (on ? "● " : "") + entry.name(), x + 4, y + 2, w - 8, text(chosen), inside(x, y, w, h));
            String tag = entry.type().label();
            write(g, tag, x + 4, y + 12, argb(TYPE_COLORS[entry.type().ordinal()], 255));
            write(g, FILE_DATE.format(Instant.ofEpochMilli(entry.modified())), x + 8 + width(tag), y + 12, muted());
        });
    }

    private void drawSummary(GuiGraphicsExtractor g, Rect area) {
        List<Item> lines = lines();
        list(g, area, "summary", lines.size(), LINE_ROW, (i, x, y, w, h) -> {
            Item item = lines.get(i);
            if (item.action() != null) row(g, x, y, w, h, false, item.action());
            float tx = x + 2 + item.indent();
            float avail = w - 4 - item.indent();
            String text = SpotifyDraw.fit(item.text(), avail);
            write(g, text, tx, y + 2, item.color());
            float after = tx + width(text) + 4;
            if (item.tail() != null) {
                String tail = SpotifyDraw.fit(item.tail(), x + w - 2 - after);
                write(g, tail, after, y + 2, item.tailColor());
                after += width(tail) + 4;
            }
            for (int color : item.swatches()) {
                RenderUtil.rect(g, after, y + 1.5f, after + 8, y + 9.5f, argb(color, 255));
                outline(g, after, y + 1.5f, 8, 8, argb(0xFFFFFF, 80));
                after += 11;
            }
        });
    }

    /** The summary column, built each frame from the selection and the open sections. */
    private List<Item> lines() {
        List<Item> out = new ArrayList<>();
        if (selected == null || summary == null) {
            out.add(Item.of("Select a config", muted()));
            return out;
        }
        if (!summary.valid()) {
            out.add(Item.of(selected.name(), text(true)));
            out.add(Item.of("Invalid file", argb(RED, 255)));
            return out;
        }
        if (picking) return pickLines(out);
        ConfigType type = selected.type();
        out.add(new Item(selected.name(), text(true), 0, type.label(), argb(TYPE_COLORS[type.ordinal()], 255), List.of(), null));
        out.add(Item.of("Saved " + SAVED_DATE.format(Instant.ofEpochMilli(selected.modified())), muted()));
        List<Integer> swatches = new ArrayList<>();
        if (summary.guiTheme() != null) swatches.add(summary.guiTheme());
        if (!swatches.isEmpty()) out.add(new Item("Theme", text(false), 0, null, 0, swatches, null));
        String on;
        if (summary.enabled() == 0) on = "On: none";
        else {
            on = "On: " + summary.enabled() + " of " + summary.modules() + " modules";
            if (summary.dominant() != null) on += " · " + summary.dominant().getName() + " " + summary.dominantPercent() + "%";
        }
        out.add(Item.of(on, text(false)));
        String anticheats = summary.anticheats().stream().map(c -> c.name() + " ×" + c.count()).collect(Collectors.joining(" · "));
        out.add(Item.of("Anticheat: " + (anticheats.isEmpty() ? "-" : anticheats), text(false)));
        for (Line line : summary.highlights()) {
            out.add(new Item(line.label(), muted(), 0, line.value(), text(false), List.of(), null));
        }
        out.add(new Item("Modules (" + summary.details().size() + ") " + (modulesOpen ? "▾" : "▸"), text(true), 0, null, 0,
                List.of(), () -> modulesOpen = !modulesOpen));
        if (!modulesOpen) return out;
        for (ModuleInfo module : summary.details()) {
            String mark = module.enabled() == null ? "·" : module.enabled() ? "●" : "○";
            int color = Boolean.TRUE.equals(module.enabled()) ? argb(accent(), 255) : text(false);
            out.add(new Item(mark + " " + module.name(), color, 6, null, 0, List.of(),
                    () -> expanded = module.name().equals(expanded) ? null : module.name()));
            if (!module.name().equals(expanded)) continue;
            for (Line setting : module.settings()) {
                out.add(new Item(setting.label(), muted(), 14, setting.value(), text(false), List.of(), null));
            }
        }
        return out;
    }

    /** Load specific: a box per category the file has, then one per module in it. */
    private List<Item> pickLines(List<Item> out) {
        out.add(Item.of("Pick what to load from " + selected.name(), text(true)));
        Set<Category> present = EnumSet.noneOf(Category.class);
        for (ModuleInfo module : summary.details()) {
            Category category = categories().get(module.name());
            if (category != null) present.add(category);
        }
        for (Category category : present) out.add(pickLine("#" + category.name(), "All " + category.getName(), 0));
        for (ModuleInfo module : summary.details()) out.add(pickLine(module.name(), module.name(), 6));
        return out;
    }

    private Item pickLine(String key, String label, float indent) {
        boolean on = picked.contains(key);
        return new Item((on ? "[x] " : "[ ] ") + label, on ? argb(accent(), 255) : text(false), indent, null, 0, List.of(), () -> {
            if (!picked.remove(key)) picked.add(key);
        });
    }

    private void drawBottom(GuiGraphicsExtractor g, Rect b) {
        float gap = 4;
        if (saving) {
            String typeLabel = "Type: " + saveType.label();
            String saveLabel = armed != null ? "Overwrite" : "Save";
            float typeW = width(typeLabel) + 10;
            float saveW = width(saveLabel) + 14;
            float cancelW = width("Cancel") + 10;
            float fieldW = b.w() - typeW - saveW - cancelW - 3 * gap;
            field(g, nameField, b.x(), b.y(), fieldW, b.h(), "Config name");
            float x = b.x() + fieldW + gap;
            button(g, x, b.y(), typeW, b.h(), typeLabel, false, () -> {
                saveType = ConfigType.values()[(saveType.ordinal() + 1) % ConfigType.values().length];
                armed = null;
                // the click unfocused the field; picking a type is part of typing the name
                focused = nameField;
            });
            x += typeW + gap;
            button(g, x, b.y(), saveW, b.h(), saveLabel, true, this::save);
            button(g, x + saveW + gap, b.y(), cancelW, b.h(), "Cancel", false, () -> saving = false);
            return;
        }
        if (renaming) {
            float renameW = width("Rename") + 14;
            float cancelW = width("Cancel") + 10;
            float fieldW = b.w() - renameW - cancelW - 2 * gap;
            field(g, nameField, b.x(), b.y(), fieldW, b.h(), "New name");
            float x = b.x() + fieldW + gap;
            button(g, x, b.y(), renameW, b.h(), "Rename", true, this::rename);
            button(g, x + renameW + gap, b.y(), cancelW, b.h(), "Cancel", false, () -> renaming = false);
            return;
        }
        if (picking) {
            float bw = (b.w() - gap) / 2;
            button(g, b.x(), b.y(), bw, b.h(), "Apply", true, this::applyPicked);
            button(g, b.x() + bw + gap, b.y(), bw, b.h(), "Cancel", false, () -> picking = false);
            return;
        }
        if (communityMode) {
            if (publishingCommunity) {
                String typeLabel = "Type: " + saveType.label();
                float typeW = width(typeLabel) + 10;
                float pubW = width("Publish") + 14;
                float cancelW = width("Cancel") + 10;
                float fieldW = b.w() - typeW - pubW - cancelW - 3 * gap;
                field(g, nameField, b.x(), b.y(), fieldW, b.h(), "Config title (e.g. Grim CPvP)");
                float x = b.x() + fieldW + gap;
                button(g, x, b.y(), typeW, b.h(), typeLabel, false, () -> {
                    saveType = ConfigType.values()[(saveType.ordinal() + 1) % ConfigType.values().length];
                    focused = nameField;
                });
                x += typeW + gap;
                button(g, x, b.y(), pubW, b.h(), "Publish", true, this::doPublishCommunity);
                button(g, x + pubW + gap, b.y(), cancelW, b.h(), "Cancel", false, () -> {
                    publishingCommunity = false;
                    focused = null;
                });
                return;
            }
            if (editingCommunity) {
                String typeLabel = "Type: " + saveType.label();
                float typeW = width(typeLabel) + 10;
                float saveW = width("Save") + 14;
                float cancelW = width("Cancel") + 10;
                float fieldW = b.w() - typeW - saveW - cancelW - 3 * gap;
                field(g, nameField, b.x(), b.y(), fieldW, b.h(), "New config title");
                float x = b.x() + fieldW + gap;
                button(g, x, b.y(), typeW, b.h(), typeLabel, false, () -> {
                    saveType = ConfigType.values()[(saveType.ordinal() + 1) % ConfigType.values().length];
                    focused = nameField;
                });
                x += typeW + gap;
                button(g, x, b.y(), saveW, b.h(), "Save", true, this::commitCommunityEdit);
                button(g, x + saveW + gap, b.y(), cancelW, b.h(), "Cancel", false, () -> {
                    editingCommunity = false;
                    focused = null;
                });
                return;
            }

            boolean isMine = selectedCommunity != null && CommunityConfigs.isMyConfig(selectedCommunity);
            if (isMine) {
                String[] labels = {"Download", "Overwrite", "Edit Info", "Delete", "Publish New", "Refresh"};
                Runnable[] actions = {
                        this::downloadCommunity,
                        this::overwriteCommunity,
                        this::startEditingCommunity,
                        this::deleteCommunity,
                        this::startPublishingCommunity,
                        this::fetchCommunity
                };
                float bw = (b.w() - gap * (labels.length - 1)) / labels.length;
                for (int i = 0; i < labels.length; i++) {
                    float x = b.x() + i * (bw + gap);
                    button(g, x, b.y(), bw, b.h(), labels[i], i == 0, actions[i]);
                }
            } else if (selectedCommunity != null) {
                String[] labels = {"Download Config", "Publish New", "Refresh List"};
                Runnable[] actions = {this::downloadCommunity, this::startPublishingCommunity, this::fetchCommunity};
                float bw = (b.w() - gap * (labels.length - 1)) / labels.length;
                for (int i = 0; i < labels.length; i++) {
                    float x = b.x() + i * (bw + gap);
                    button(g, x, b.y(), bw, b.h(), labels[i], i == 0, actions[i]);
                }
            } else {
                String[] labels = {"Publish New", "Refresh List"};
                Runnable[] actions = {this::startPublishingCommunity, this::fetchCommunity};
                float bw = (b.w() - gap * (labels.length - 1)) / labels.length;
                for (int i = 0; i < labels.length; i++) {
                    float x = b.x() + i * (bw + gap);
                    button(g, x, b.y(), bw, b.h(), labels[i], i == 0, actions[i]);
                }
            }
            return;
        }
        String[] labels = {"Load", "Load specific", "Save as", "Rename", "Delete", "Publish", "Open folder"};
        Runnable[] actions = {this::load, this::startPicking, this::startSaving, this::startRenaming, this::delete, this::publishSelected, this::openFolder};
        // Nothing to load from no selection or an invalid file: Load and Load specific are drawn dimmed.
        boolean loadable = selected != null && summary != null && summary.valid();
        float bw = (b.w() - gap * (labels.length - 1)) / labels.length;
        for (int i = 0; i < labels.length; i++) {
            float x = b.x() + i * (bw + gap);
            if (i < 2 && !loadable) dimButton(g, x, b.y(), bw, b.h(), labels[i]);
            else button(g, x, b.y(), bw, b.h(), labels[i], i == 0, actions[i]);
        }
    }

    private void downloadCommunity() {
        if (selectedCommunity == null) return;
        flash("Downloading " + selectedCommunity.name() + "...", false);
        CommunityConfigs.download(selectedCommunity.id()).thenAccept(payload -> {
            if (MC != null) {
                MC.execute(() -> {
                    if (payload == null || payload.isBlank()) {
                        flash("Failed to download " + selectedCommunity.name(), true);
                        return;
                    }
                    try {
                        ConfigType type = ConfigType.ALL;
                        try {
                            type = ConfigType.valueOf(selectedCommunity.category().toUpperCase(Locale.ROOT));
                        } catch (Exception ignored) {}
                        String safeName = selectedCommunity.name().replaceAll("[^a-zA-Z0-9_\\- ]", "").trim();
                        if (safeName.isEmpty()) safeName = "community_" + selectedCommunity.id();
                        Path target = Manager.CONFIG.files().file(type, safeName);
                        if (target.getParent() != null) Files.createDirectories(target.getParent());
                        Files.writeString(target, payload, StandardCharsets.UTF_8);
                        refresh();
                        flash("Saved community config to " + type.label() + "/" + safeName, false);
                    } catch (Exception e) {
                        flash("Failed to save downloaded config", true);
                    }
                });
            }
        });
    }

    private void publishSelected() {
        if (selected == null) {
            flash("No config selected to publish", true);
            return;
        }
        String key = "publish:" + selected.path();
        if (!key.equals(armed)) {
            armed = key;
            flash("Publish as " + CommunityConfigs.getAuthorNick() + "? Click again to confirm", false);
            return;
        }
        armed = null;
        try {
            String content = Files.readString(selected.path(), StandardCharsets.UTF_8);
            flash("Publishing...", false);
            CommunityConfigs.publish(null, selected.name(), "Community shared preset", selected.type().label(), content)
                    .thenAccept(res -> {
                        if (MC != null) {
                            MC.execute(() -> {
                                flash(res.message(), !res.success());
                            });
                        }
                    });
        } catch (Exception e) {
            flash("Error reading config to publish", true);
        }
    }

    private void startPublishingCommunity() {
        publishingCommunity = true;
        editingCommunity = false;
        nameField.set("");
        saveType = ConfigType.ALL;
        armed = null;
        focused = nameField;
    }

    private void doPublishCommunity() {
        String name = nameField.text().trim();
        if (name.length() < 2 || name.length() > 40) {
            flash("Name must be between 2 and 40 characters", true);
            return;
        }
        String content = Manager.CONFIG.exportState(saveType);
        flash("Publishing to community...", false);
        CommunityConfigs.publish(null, name, "Shared preset by " + CommunityConfigs.getAuthorNick(), saveType.label(), content)
                .thenAccept(res -> {
                    if (MC != null) {
                        MC.execute(() -> {
                            flash(res.message(), !res.success());
                            if (res.success()) {
                                publishingCommunity = false;
                                focused = null;
                                fetchCommunity();
                            }
                        });
                    }
                });
    }

    private void startEditingCommunity() {
        if (selectedCommunity == null || !CommunityConfigs.isMyConfig(selectedCommunity)) return;
        editingCommunity = true;
        publishingCommunity = false;
        nameField.set(selectedCommunity.name());
        try {
            saveType = ConfigType.valueOf(selectedCommunity.category().toUpperCase(Locale.ROOT));
        } catch (Exception ignored) {
            saveType = ConfigType.ALL;
        }
        armed = null;
        focused = nameField;
    }

    private void commitCommunityEdit() {
        if (selectedCommunity == null) return;
        String newName = nameField.text().trim();
        if (newName.length() < 2 || newName.length() > 40) {
            flash("Name must be between 2 and 40 characters", true);
            return;
        }
        flash("Saving changes...", false);
        CommunityConfigs.publish(selectedCommunity.id(), newName, selectedCommunity.description(), saveType.label(), null)
                .thenAccept(res -> {
                    if (MC != null) {
                        MC.execute(() -> {
                            flash(res.message(), !res.success());
                            if (res.success()) {
                                editingCommunity = false;
                                focused = null;
                                fetchCommunity();
                            }
                        });
                    }
                });
    }

    private void overwriteCommunity() {
        if (selectedCommunity == null || !CommunityConfigs.isMyConfig(selectedCommunity)) return;
        String key = "overwrite_comm:" + selectedCommunity.id();
        if (!key.equals(armed)) {
            armed = key;
            flash("Overwrite " + selectedCommunity.name() + " with active settings? Click again", false);
            return;
        }
        armed = null;
        ConfigType type = ConfigType.ALL;
        try {
            type = ConfigType.valueOf(selectedCommunity.category().toUpperCase(Locale.ROOT));
        } catch (Exception ignored) {}
        String liveJson = Manager.CONFIG.exportState(type);
        flash("Overwriting community config...", false);
        CommunityConfigs.publish(selectedCommunity.id(), selectedCommunity.name(), selectedCommunity.description(), selectedCommunity.category(), liveJson)
                .thenAccept(res -> {
                    if (MC != null) {
                        MC.execute(() -> {
                            flash(res.message(), !res.success());
                            if (res.success()) fetchCommunity();
                        });
                    }
                });
    }

    private void deleteCommunity() {
        if (selectedCommunity == null || !CommunityConfigs.isMyConfig(selectedCommunity)) return;
        String key = "delete_comm:" + selectedCommunity.id();
        if (!key.equals(armed)) {
            armed = key;
            flash("Delete " + selectedCommunity.name() + " from community? Click again", true);
            return;
        }
        armed = null;
        flash("Deleting from community...", false);
        CommunityConfigs.delete(selectedCommunity.id())
                .thenAccept(res -> {
                    if (MC != null) {
                        MC.execute(() -> {
                            flash(res.message(), !res.success());
                            if (res.success()) {
                                selectedCommunity = null;
                                fetchCommunity();
                            }
                        });
                    }
                });
    }

    /** A button that does nothing right now: no hover, muted label, no hit. */
    private void dimButton(GuiGraphicsExtractor g, float x, float y, float w, float h, String label) {
        RenderUtil.rect(g, x, y, x + w, y + h, argb(0x000000, 90));
        outline(g, x, y, w, h, argb(accent(), 60));

        String shown = SpotifyDraw.fit(label, w - 4);
        write(g, shown, x + (w - width(shown)) / 2f, y + (h - fontH()) / 2f + 1, argb(0x808080, 180));
    }

    private void drawMessage(GuiGraphicsExtractor g, float x, float y, float w) {
        if (message.isEmpty() || System.currentTimeMillis() - messageAt > MESSAGE_MS) return;
        scroll(g, message, x, y, w, messageError ? argb(RED, 255) : argb(accent(), 255), true);
    }

    private void flash(String text, boolean error) {
        message = text;
        messageError = error;
        messageAt = System.currentTimeMillis();
    }

    // ---- actions ----

    private void startPicking() {
        if (selected == null || summary == null || !summary.valid()) return;
        picked.clear();
        picking = true;
        scroll.put("summary", 0f);
    }

    private void startSaving() {
        saving = true;
        renaming = false;
        picking = false;
        nameField.set(selected != null ? selected.name() : "");
        saveType = selected != null ? selected.type() : filter != null ? filter : ConfigType.ALL;
        armed = null;
        focused = nameField;
    }

    private void startRenaming() {
        if (selected == null) return;
        renaming = true;
        picking = false;
        nameField.set(selected.name());
        focused = nameField;
    }

    private void load() {
        if (selected == null || summary == null || !summary.valid()) return;
        boolean ok = Manager.CONFIG.load(selected.type(), selected.name());
        flash(ok ? "Loaded " + selected.name() : "Failed to load " + selected.name(), !ok);
    }

    private void applyPicked() {
        if (selected == null) return;
        if (picked.isEmpty()) {
            flash("Nothing picked", true);
            return;
        }
        int applied = Manager.CONFIG.loadSpecific(selected.type(), selected.name(),
                m -> picked.contains(m.getName()) || picked.contains("#" + m.getCategory().name()));
        if (applied < 0) flash("Failed to load " + selected.name(), true);
        else if (applied == 0) flash("Nothing matched in " + selected.name(), true);
        else flash("Loaded " + applied + " modules from " + selected.name(), false);
        picking = false;
    }

    private void save() {
        String name = nameField.text().trim();
        if (!ConfigFiles.validName(name)) {
            flash("Invalid name", true);
            return;
        }
        String key = "overwrite:" + saveType + ":" + name;
        if (Manager.CONFIG.exists(saveType, name) && !key.equals(armed)) {
            armed = key;
            flash("Already exists: Save again to overwrite", true);
            return;
        }
        Manager.CONFIG.save(saveType, name);
        if (saveType == ConfigType.ALL) Manager.CONFIG.setCurrentConfig(name);
        armed = null;
        saving = false;
        focused = null;
        refresh();
        select(saveType, name);
        flash("Saved " + saveType.label() + " config " + name, false);
    }

    private void rename() {
        if (selected == null) return;
        String to = nameField.text().trim();
        if (!ConfigFiles.validName(to)) {
            flash("Invalid name", true);
            return;
        }
        boolean ok = Manager.CONFIG.rename(selected.type(), selected.name(), to);
        if (ok) {
            renaming = false;
            focused = null;
            ConfigType type = selected.type();
            refresh();
            select(type, to);
        }
        flash(ok ? "Renamed to " + to : "Could not rename (name taken?)", !ok);
    }

    private void delete() {
        if (selected == null) return;
        String key = "delete:" + selected.path();
        if (!key.equals(armed)) {
            armed = key;
            flash("Delete again to confirm", true);
            return;
        }
        boolean ok = Manager.CONFIG.delete(selected.type(), selected.name());
        armed = null;
        flash(ok ? "Deleted " + selected.name() : "Failed to delete " + selected.name(), !ok);
        selected = null;
        summary = null;
        refresh();
    }

    private void openFolder() {
        Blaze3D.openPath(Manager.CONFIG.files().dir(selected != null ? selected.type() : filter != null ? filter : ConfigType.ALL));
    }

    // ---- pieces (as on the Spotify page) ----

    private void list(GuiGraphicsExtractor g, Rect area, String key, int count, int rowH, RowDrawer drawer) {
        float max = Math.max(0, count * rowH - area.h());
        float offset = Math.max(0, Math.min(max, scroll.getOrDefault(key, 0f)));
        scroll.put(key, offset);
        scrollAreas.add(new ScrollArea(area, key));
        clip = area;
        g.enableScissor(Math.round(area.x()), Math.round(area.y()), Math.round(area.right()), Math.round(area.bottom()));
        for (int i = (int) (offset / rowH); i < count; i++) {
            float y = area.y() + i * rowH - offset;
            if (y >= area.bottom()) break;
            drawer.draw(i, area.x(), y, area.w(), rowH);
        }
        g.disableScissor();
        clip = null;
        if (max > 0) {
            float barH = Math.max(10, area.h() * area.h() / (count * rowH));
            float barY = area.y() + (area.h() - barH) * (offset / max);
            RenderUtil.rect(g, area.right() - 2, barY, area.right(), barY + barH, argb(0xFFFFFF, 60));
        }
    }

    private void row(GuiGraphicsExtractor g, float x, float y, float w, float h, boolean selected, Runnable action) {
        boolean hover = inside(x, y, w, h);
        if (hover || selected) RenderUtil.rect(g, x, y, x + w, y + h, argb(selected ? accent() : 0xFFFFFF, hover ? 40 : 25));
        hit(x, y, w, h, action);
    }

    private void card(GuiGraphicsExtractor g, Rect r) {
        RenderUtil.rect(g, r.x(), r.y(), r.right(), r.bottom(), argb(0x000000, 100));
        outline(g, r.x(), r.y(), r.w(), r.h(), argb(accent(), 255));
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
            scroll(g, placeholder, x + 4, ty, w - 8, muted(), true);
        } else {
            boolean blink = active && System.currentTimeMillis() / 500 % 2 == 0;
            write(g, value + (blink ? "_" : ""), x + 4, ty, text(false));
        }
        hit(x, y, w, h, () -> focused = field);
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

    /** {@code s} in {@code w} from {@code x}: too long, it scrolls while {@code moving}, otherwise it is cut with "...". */
    private void scroll(GuiGraphicsExtractor g, String s, float x, float y, float w, int color, boolean moving) {
        Marquee.draw(g, s, x, y, w, moving, (t, dx) -> write(g, t, dx, y, color));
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

    // ---- input (page coordinates) ----

    public void mouseClicked(double x, double y, int button) {
        focused = null;
        String before = armed;
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (!hit.contains(x, y)) continue;
                hit.click().at(x, y);
                break;
            }
        }
        // A second click arms or fires; anything else in between disarms.
        if (Objects.equals(armed, before)) armed = null;
    }

    public void mouseScrolled(double x, double y, double amount) {
        for (ScrollArea area : scrollAreas) {
            if (!area.rect().contains(x, y)) continue;
            scroll.merge(area.key(), (float) (-amount * SCROLL_STEP), Float::sum);
            return;
        }
    }

    /** True when the page took the key; false lets Escape go back to the modules. */
    public boolean keyPressed(int key, boolean ctrl) {
        if (focused != null) {
            switch (key) {
                case InputConstants.KEY_ESCAPE -> focused = null;
                case InputConstants.KEY_BACKSPACE -> focused.backspace();
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    if (saving) save();
                    else if (renaming) rename();
                    else if (publishingCommunity) doPublishCommunity();
                    else if (editingCommunity) commitCommunityEdit();
                }
                case InputConstants.KEY_V -> {
                    if (ctrl) focused.paste(MC.keyboardHandler.getClipboard());
                }
                default -> {
                }
            }
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE && (saving || renaming || picking || publishingCommunity || editingCommunity)) {
            saving = false;
            renaming = false;
            picking = false;
            publishingCommunity = false;
            editingCommunity = false;
            armed = null;
            return true;
        }
        return false;
    }

    public void charTyped(char c) {
        if (focused != null) focused.type(c);
    }

    /** A text field has the keyboard. */
    public boolean typing() {
        return focused != null;
    }
}

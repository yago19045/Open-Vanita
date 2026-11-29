package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import vanita.client.impl.event.events.DisconnectEvent;
import vanita.client.impl.event.events.PacketEvent;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.event.events.Render3DEvent;
import vanita.client.impl.management.Manager;
import vanita.client.impl.management.managers.WaypointManager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.EnumSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.chat.ChatUtil;
import vanita.client.impl.util.combat.PopTracker;
import vanita.client.impl.util.log.Log;
import vanita.client.impl.util.render.FillRenderer;
import vanita.client.impl.util.render.LineRenderer;
import vanita.client.impl.util.render.RenderUtil;
import vanita.client.impl.util.render.WorldToScreen;
import vanita.client.impl.util.render.chams.ChamsHolder;
import vanita.client.impl.util.render.chams.ChamsRenderTypes;
import vanita.client.impl.util.render.chams.ChamsStyle;
import vanita.client.impl.util.render.chams.PopGhosts;

import java.awt.Color;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

/**
 * Marks where players logged out: a player that leaves the world and, within {@link #PENDING_MS}, the tab list too
 * logged out there (one only out of render distance stays listed). The spot keeps their hitbox, health, pops and a
 * copy of their model; it goes when they join again, and only shows on the server and in the dimension it was left in.
 */
@AutoService(Module.class)
public class LogoutSpots extends Module {
    public static LogoutSpots INSTANCE;

    public enum Model {None, Simple, Complex, Both}

    public enum Position {None, Coordinates, Distance}

    /** Distance at its maximum draws every spot, however far. */
    private static final int UNLIMITED = 301;
    /** How long a player that left the world may take to leave the tab list as well. */
    private static final long PENDING_MS = 300;
    private static final long CLEANUP_MS = 5000;
    /** The nametag's text, in blocks per GUI pixel at TextScale 1, and how far it may shrink or grow on screen. */
    private static final float TEXT_BLOCKS = 0.02f;
    private static final float MIN_TEXT = 0.5f;
    private static final float MAX_TEXT = 1.5f;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    public final NumberSetting distance = num("Distance", "How far the spots are drawn", 16, UNLIMITED, 128, 1, null, "Unlimited").withSuffix("m");
    public final EnumSetting<Model> model = enm("Model", "Simple draws the hitbox; Complex the player's model; Both draws both", Model.None);
    public final BooleanSetting textured = bool("Textured", "The model keeps the player's skin and armor", this::complex, false);
    public final NumberSetting alpha = num("Alpha", "Opacity of the model's colors", this::complex, 0.0, 1.0, 0.5, 0.05, null, null);
    public final NumberSetting width = num("Width", "Width of the outlines", 0.5, 3.0, 1.0, 0.1);
    public final BooleanSetting tracer = bool("Tracer", "A line from you to every spot", false);
    public final NumberSetting tracerWidth = num("TracerWidth", "Width of the tracer", 0.1, 1.0, 1.0, 0.1).in(tracer);
    public final BooleanSetting nameTag = bool("NameTag", "The name and details over the spot", true);
    public final NumberSetting textScale = num("TextScale", "Size of the nametag", 0.5, 3.0, 1.0, 0.1).in(nameTag);
    public final EnumSetting<Position> position = enm("Position", "Coordinates or distance of the spot in the nametag", Position.None).in(nameTag);
    public final BooleanSetting time = bool("Time", "The hour they logged out", false).in(nameTag);
    public final BooleanSetting health = bool("Health", "The health they logged out with", true).in(nameTag);
    public final BooleanSetting totems = bool("Totems", "The totems they popped", false).in(nameTag);
    public final BooleanSetting notify = bool("Notify", "A chat message when a player logs out or a spot's player logs back in", false);
    public final BooleanSetting login = bool("Login", "When they log back in", true).in(notify);
    public final BooleanSetting logout = bool("Logout", "When they log out", true).in(notify);
    public final BooleanSetting sound = bool("Sound", "A sound with the message", false).in(notify);
    public final GroupSetting colors = group("Colors");
    public final ColorSetting modelFill = color("ModelFill", "Fill of the model", new Color(1019058687, true), true).in(colors);
    public final ColorSetting modelLine = color("ModelLine", "Outline of the model, and the tracer", new Color(-423781889, true), true).shade(Shade.LIGHTER).in(colors);
    public final ColorSetting boxFill = color("BoxFill", "Fill of the hitbox", new Color(1019058687, true), true).in(colors);
    public final ColorSetting boxLine = color("BoxLine", "Outline of the hitbox", new Color(-423781889, true), true).shade(Shade.LIGHTER).in(colors);
    public final ColorSetting nameTagColor = color("NameTagColor", "Text of the nametag", new Color(-289564161, true), true).shade(Shade.PALE).in(colors);
    public final ColorSetting fillColor = color("FillColor", "Background of the nametag", new Color(1292503562, true), true).in(colors);
    public final GroupSetting filter = group("Filter");
    public final BooleanSetting ignoreFriends = bool("IgnoreFriends", "Friends leave no spot", false).in(filter);
    public final BooleanSetting ignoreNakeds = bool("IgnoreNakeds", "Players without armor leave no spot", false).in(filter);

    /**
     * Where {@code name} logged out.
     *
     * @param model the player's frozen render state, or null when it could not be taken
     */
    public record Spot(String name, UUID uuid, AABB box, String server, String dimension, float health, int pops,
                       long time, EntityRenderState model) {
        public Vec3 center() {
            return box.getCenter();
        }

        Spot withoutModel() {
            return new Spot(name, uuid, box, server, dimension, health, pops, time, null);
        }
    }

    private record Pending(Player player, long since) {
    }

    /** By name, as the tab list knows them. Written on the client thread; drawn from the render thread. */
    private final Map<String, Spot> spots = new ConcurrentHashMap<>();
    private final List<Pending> pending = new ArrayList<>();
    /** The other players in the world last tick. */
    private Map<UUID, Player> seen = new HashMap<>();
    private String lastServer;
    private long lastCleanup;
    private boolean loggedModel;

    public LogoutSpots() {
        super("LogoutSpots", "Marks where players logged out", Category.RENDER);
        INSTANCE = this;
        setDrawn(false);
        listen(PacketEvent.Receive.class, this::onPacket);
        listen(DisconnectEvent.class, e -> forgetPlayers());
    }

    private boolean complex() {
        return model.get() == Model.Complex || model.get() == Model.Both;
    }

    private boolean simple() {
        return model.get() == Model.Simple || model.get() == Model.Both;
    }

    private void forgetPlayers() {
        pending.clear();
        seen = new HashMap<>();
    }

    @Override
    public void onToggle() {
        super.onToggle();
        spots.clear();
        forgetPlayers();
    }

    /** Whether the frame's Chams render types are needed for the models of the spots. */
    public static boolean modelsShown() {
        return INSTANCE != null && INSTANCE.isEnabled() && INSTANCE.complex() && !INSTANCE.spots.isEmpty();
    }

    /** The spots on this server and in this dimension, within Distance. */
    public List<Spot> visibleSpots() {
        List<Spot> out = new ArrayList<>();
        if (MC.level == null || MC.player == null) return out;
        double max = distance.getDouble();
        Vec3 camera = MC.gameRenderer.mainCamera().position();
        for (Spot spot : here()) {
            if (max < UNLIMITED && spot.center().distanceTo(camera) > max) continue;
            out.add(spot);
        }
        return out;
    }

    /** The hitboxes of the spots on this server and in this dimension while the module is on, for AutoTrap's Logout. */
    public static List<AABB> spotBoxes() {
        List<AABB> out = new ArrayList<>();
        if (INSTANCE == null || !INSTANCE.isEnabled() || MC.level == null) return out;
        for (Spot spot : INSTANCE.here()) out.add(spot.box());
        return out;
    }

    private List<Spot> here() {
        List<Spot> out = new ArrayList<>();
        if (MC.level == null) return out;
        String server = WaypointManager.server();
        String dimension = dimensionKey();
        for (Spot spot : spots.values()) {
            if (spot.server().equals(server) && spot.dimension().equals(dimension)) out.add(spot);
        }
        return out;
    }

    private static String dimensionKey() {
        return MC.level == null ? "" : MC.level.dimension().toString();
    }

    @Override
    public void onTick() {
        if (MC.level == null || MC.player == null || MC.getConnection() == null) return;
        String server = WaypointManager.server();
        // Another server: the spots of the last one are of no use.
        if (lastServer != null && !lastServer.equals(server)) spots.clear();
        lastServer = server;

        long now = Util.getMillis();
        Map<UUID, Player> current = new HashMap<>();
        for (Player player : MC.level.players()) {
            if (player != MC.player) current.put(player.getUUID(), player);
        }
        for (Player gone : seen.values()) {
            if (!current.containsKey(gone.getUUID()) && accepts(gone)) pending.add(new Pending(gone, now));
        }
        seen = current;

        ClientPacketListener connection = MC.getConnection();
        Iterator<Pending> it = pending.iterator();
        while (it.hasNext()) {
            Pending entry = it.next();
            Player player = entry.player();
            String name = player.getGameProfile().name();
            if (!listed(connection, name)) {
                spots.put(name, capture(player, server));
                if (notify.get() && logout.get()) message(name + " logged out at " + coordinates(player.getBoundingBox().getCenter()));
                it.remove();
            } else if (now - entry.since() >= PENDING_MS) {
                // Still listed: they only went out of render distance.
                it.remove();
            }
        }

        if (now - lastCleanup >= CLEANUP_MS) {
            lastCleanup = now;
            // A login the packet did not tell us about: that player's spot goes.
            spots.keySet().removeIf(name -> listed(connection, name));
        }
    }

    /** A dead player, a friend or one without armor (per Filter) leaves no spot. */
    private boolean accepts(Player player) {
        if (player.deathTime > 0 || player.getHealth() + player.getAbsorptionAmount() <= 0f) return false;
        if (ignoreFriends.get() && Manager.FRIEND.contains(player.getGameProfile().name())) return false;
        return !ignoreNakeds.get() || armored(player);
    }

    private static boolean armored(Player player) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.isArmor() && !player.getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }

    private static boolean listed(ClientPacketListener connection, String name) {
        for (PlayerInfo info : connection.getOnlinePlayers()) {
            if (info.getProfile().name().equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    private Spot capture(Player player, String server) {
        EntityRenderState state = null;
        try {
            state = MC.getEntityRenderDispatcher().extractEntity(player, 1f);
            PopGhosts.freeze(state);
        } catch (Throwable t) {
            state = null;
            if (!loggedModel) {
                loggedModel = true;
                Log.error("LogoutSpots failed to copy a player's model", t);
            }
        }
        return new Spot(player.getGameProfile().name(), player.getUUID(), player.getBoundingBox(), server, dimensionKey(),
                player.getHealth() + player.getAbsorptionAmount(), PopTracker.pops(player), System.currentTimeMillis(), state);
    }

    /** Network thread: a player joining again takes their spot away, on the client thread. */
    private void onPacket(PacketEvent.Receive event) {
        if (!(event.packet() instanceof ClientboundPlayerInfoUpdatePacket packet)) return;
        for (ClientboundPlayerInfoUpdatePacket.Entry entry : packet.newEntries()) {
            if (entry.profile() == null) continue;
            String name = entry.profile().name();
            MC.execute(() -> {
                Spot removed = spots.remove(name);
                if (removed != null && notify.get() && login.get()) message(name + " logged back in");
            });
        }
    }

    private void message(String text) {
        ChatUtil.sendMessage(text);
        if (sound.get()) MC.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f));
    }

    private static String coordinates(Vec3 at) {
        return String.format(Locale.ROOT, "%.1f, %.1f, %.1f", at.x, at.y, at.z);
    }

    @Override
    public void onRender3D(Render3DEvent event) {
        if (MC.player == null || spots.isEmpty()) return;
        List<Spot> shown = visibleSpots();
        if (shown.isEmpty() || (!simple() && !tracer.get())) return;
        if (simple()) {
            try (FillRenderer fills = FillRenderer.begin(event.poseStack())) {
                for (Spot spot : shown) fills.box(spot.box(), boxFill.getRGB());
            }
        }
        try (LineRenderer lines = LineRenderer.begin(event.poseStack())) {
            Vec3 eye = MC.player.getEyePosition(event.partialTicks());
            for (Spot spot : shown) {
                if (simple()) lines.box(spot.box(), boxLine.getRGB(), width.getFloat());
                if (tracer.get()) {
                    Vec3 center = spot.center();
                    lines.line(eye.x, eye.y, eye.z, center.x, center.y, center.z, modelLine.getRGB(), tracerWidth.getFloat() * 2f);
                }
            }
        }
    }

    /**
     * Tail of submitEntities: the models of the spots go through the dispatcher like any entity, in the Chams of the
     * Colors. Each gets its own pose stack; one that throws loses its model and the others still draw.
     */
    public static void submitModels(LevelRenderState levelState, SubmitNodeCollector collector) {
        if (!modelsShown() || !ChamsRenderTypes.ready()) return;
        LogoutSpots module = INSTANCE;
        // Alpha at 0.5 keeps the colours as they are; 1 doubles their opacity, 0 hides them.
        float fade = module.alpha.getFloat() * 2f;
        int flags = module.textured.get() ? ChamsStyle.MODEL : 0;
        ChamsStyle style = new ChamsStyle(ChamsStyle.fadeAlpha(module.modelFill.getRGB(), fade),
                ChamsStyle.fadeAlpha(module.modelLine.getRGB(), fade), 0, module.width.getFloat(), 0f, flags);
        Vec3 camera = levelState.cameraRenderState.pos;
        EntityRenderDispatcher dispatcher = MC.getEntityRenderDispatcher();
        for (Spot spot : module.visibleSpots()) {
            EntityRenderState state = spot.model();
            if (state == null) continue;
            ((ChamsHolder) state).vanita$setChams(style);
            try {
                dispatcher.submit(state, levelState.cameraRenderState,
                        state.x - camera.x, state.y - camera.y, state.z - camera.z, new PoseStack(), collector);
            } catch (Throwable t) {
                module.spots.computeIfPresent(spot.name(), (name, s) -> s.withoutModel());
                if (!module.loggedModel) {
                    module.loggedModel = true;
                    Log.error("LogoutSpots failed to draw a player's model", t);
                }
            }
        }
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        if (!nameTag.get() || MC.player == null || spots.isEmpty()) return;
        GuiGraphicsExtractor ctx = event.context();
        for (Spot spot : visibleSpots()) {
            Vec3 top = new Vec3(spot.center().x, spot.box().maxY + 0.5, spot.center().z);
            Optional<Vector3f> screen = WorldToScreen.projectToGui(top);
            if (screen.isEmpty()) continue;
            Vector3f at = screen.get();
            float perBlock = WorldToScreen.guiUnitsPerBlock(Math.max(0.05f, at.z));
            if (perBlock <= 0f) continue;
            float size = textScale.getFloat() * Math.clamp(TEXT_BLOCKS * perBlock, MIN_TEXT, MAX_TEXT);
            String text = label(spot);
            float w = Manager.FONT.width(text);
            float h = Manager.FONT.height();
            ctx.pose().pushMatrix();
            ctx.pose().translate(at.x, at.y);
            ctx.pose().scale(size, size);
            RenderUtil.rect(ctx, -w / 2f - 2, -h / 2f - 1, w / 2f + 2, h / 2f + 1, fillColor.getRGB());
            Manager.FONT.draw(ctx, text, -w / 2f, -h / 2f, nameTagColor.getRGB(), true);
            ctx.pose().popMatrix();
        }
    }

    /** "name logout spot" and the details chosen under NameTag. */
    private String label(Spot spot) {
        StringBuilder out = new StringBuilder(spot.name()).append(" logout spot");
        Vec3 center = spot.center();
        switch (position.get()) {
            case Coordinates -> out.append(String.format(Locale.ROOT, " X: %.1f, Y: %.1f, Z: %.1f", center.x, center.y, center.z));
            case Distance -> out.append(String.format(Locale.ROOT, " %.1fm", center.distanceTo(MC.player.position())));
            case None -> {
            }
        }
        if (time.get()) out.append(' ').append(CLOCK.format(Instant.ofEpochMilli(spot.time())));
        if (health.get()) out.append(" (").append(Math.round(spot.health())).append("hp)");
        if (totems.get()) out.append(" -").append(spot.pops());
        return out.toString();
    }
}

package vanita.client.impl.modules.categories.render;

import com.google.auto.service.AutoService;
import vanita.client.impl.event.events.Render2DEvent;
import vanita.client.impl.irc.IrcBadge;
import vanita.client.impl.modules.categories.client.IRC;
import net.minecraft.client.renderer.RenderPipelines;
import vanita.client.impl.management.Manager;
import vanita.client.impl.modules.Module;
import vanita.client.impl.setting.settings.BooleanSetting;
import vanita.client.impl.setting.settings.ColorSetting;
import vanita.client.impl.setting.settings.GroupSetting;
import vanita.client.impl.setting.settings.NumberSetting;
import vanita.client.impl.theme.Shade;
import vanita.client.impl.util.combat.PopTracker;
import vanita.client.impl.util.render.WorldToScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static vanita.client.impl.util.wrapper.Wrapper.MC;

@AutoService(Module.class)
public class Nametags extends Module {
    public static Nametags INSTANCE;

    private static final EquipmentSlot[] ARMOR = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final int ITEM_SIZE = 16;
    private static final int PADDING = 2;
    /** Space between the IRC moon and the name. */
    private static final int BADGE_GAP = 2;
    /** Same world size as the vanilla nametag text. */
    private static final float BLOCKS_PER_TEXT_PIXEL = 0.025f;
    /** Stops the tag from blowing up when the camera is inside or right next to the player. */
    private static final float MIN_DEPTH = 1.0f;

    public final NumberSetting scale = num("Scale", "Tag size", 0.1f, 3.0f, 1.2f);
    public final GroupSetting targets = group("Targets");
    public final BooleanSetting players = bool("Players", "Show player nametags", true).in(targets);
    public final BooleanSetting pearl = bool("Pearl", "Show the thrower's name on ender pearls", false).in(targets);
    public final BooleanSetting health = bool("Health", "Show health", true);
    public final BooleanSetting ping = bool("Ping", "Show ping", true);
    public final BooleanSetting distance = bool("Distance", "Show distance", false);
    public final BooleanSetting pops = bool("Pops", "Show totems popped since the player last died", true);
    public final BooleanSetting items = bool("Items", "Show held items and armor", true);
    public final BooleanSetting background = bool("Background", "Draw a background behind the text", true);
    public final BooleanSetting glow = bool("Glow", "Soft glow around nametag text; requires the custom Font", false);
    public final NumberSetting glowRadius = num("Radius", "How far the text glow spreads", 0.5, 6.0, 2.0, 0.5).withSuffix("px").in(glow);
    public final NumberSetting glowStrength = num("Strength", "Text glow brightness", 1, 100, 60, 1, null, null).withSuffix("%").in(glow);
    public final BooleanSetting glowCustom = bool("CustomColor", "Use a single glow colour instead of the text colour", false).in(glow);
    public final ColorSetting glowColor = color("Color", "Glow colour", glowCustom::get, new Color(70, 130, 255), false).in(glow);
    public final ColorSetting backgroundColor = color("BackgroundColor", "Background color",
            background::get, new Color(0, 0, 0, 110), true).shade(Shade.DEEP);
    public final ColorSetting nameColor = color("NameColor", "Name color", new Color(255, 255, 255, 255), false).shade(Shade.PALE);
    public final ColorSetting friendColor = color("FriendColor", "Name color of your friends", new Color(85, 255, 255, 255), false).shade(Shade.SHIFT);
    public final BooleanSetting droppedItems = bool("DroppedItems", "Tags on dropped items with their name and count", false);
    public final NumberSetting itemScale = num("ItemScale", "Dropped item tag size", droppedItems::get, 0.3f, 3.0f, 0.8f);
    public final NumberSetting itemRange = num("ItemRange", "Dropped items this close get a tag", droppedItems::get, 1, 64, 16, 1, null, null).withSuffix("m");
    public final ColorSetting itemColor = color("ItemColor", "Dropped item name color", droppedItems::get, new Color(255, 255, 255, 255), false).shade(Shade.LIGHTER);
    public final ColorSetting countColor = color("CountColor", "Dropped item count color", droppedItems::get, new Color(255, 200, 60, 255), false).shade(Shade.PALE);

    public Nametags() {
        super("Nametags", "Better nametags for players", Category.RENDER);
        INSTANCE = this;
    }

    @Override
    public void onRender2D(Render2DEvent event) {
        if (MC.level == null || MC.player == null) return;
        float partial = event.delta();

        if (droppedItems.get()) drawItemTags(event.context(), partial);

        if (pearl.get()) drawPearlTags(event.context(), partial);
        if (!players.get()) return;

        List<Player> players = new ArrayList<>();
        for (Player p : MC.level.players()) {
            if (p != MC.player && p.isAlive()) players.add(p);
        }
        // Far tags first, so nearer ones end up on top.
        players.sort(Comparator.comparingDouble((Player p) -> MC.player.distanceToSqr(p)).reversed());

        for (Player player : players) {
            Vec3 feet = player.getPosition(partial);
            Vec3 anchor = feet.add(0, player.getBbHeight() + 0.3, 0);
            Optional<Vector3f> screen = WorldToScreen.projectToGui(anchor);
            if (screen.isEmpty()) continue;
            drawTag(event.context(), player, screen.get(), cameraDistance(feet));
        }
    }

    private void drawPearlTags(GuiGraphicsExtractor ctx, float partial) {
        for (Entity entity : MC.level.entitiesForRendering()) {
            if (!(entity instanceof ThrownEnderpearl thrown) || !thrown.isAlive()
                    || !(thrown.getOwner() instanceof Player owner)) continue;
            Vec3 feet = thrown.getPosition(partial);
            Optional<Vector3f> screen = WorldToScreen.projectToGui(feet.add(0, thrown.getBbHeight() + 0.25, 0));
            if (screen.isEmpty()) continue;
            drawText(ctx, List.of(new Segment(owner.getName().getString(), nameColor.get().getRGB())),
                    false, screen.get(), scale.getFloat(), cameraDistance(feet));
            ctx.pose().popMatrix();
        }
    }

    /** Under the player tags: far items first, so nearer ones end up on top. */
    private void drawItemTags(GuiGraphicsExtractor ctx, float partial) {
        double range = itemRange.getDouble();
        List<ItemEntity> drops = new ArrayList<>();
        for (Entity entity : MC.level.entitiesForRendering()) {
            if (entity instanceof ItemEntity item && item.isAlive() && !item.getItem().isEmpty()
                    && MC.player.distanceToSqr(item) <= range * range) {
                drops.add(item);
            }
        }
        drops.sort(Comparator.comparingDouble((ItemEntity item) -> MC.player.distanceToSqr(item)).reversed());
        for (ItemEntity item : drops) {
            Vec3 feet = item.getPosition(partial);
            Vec3 anchor = feet.add(0, item.getBbHeight() + 0.25, 0);
            Optional<Vector3f> screen = WorldToScreen.projectToGui(anchor);
            if (screen.isEmpty()) continue;
            ItemStack stack = item.getItem();
            List<Segment> segments = List.of(
                    new Segment(stack.getHoverName().getString(), itemColor.get().getRGB()),
                    new Segment(" x" + stack.getCount(), countColor.get().getRGB()));
            drawText(ctx, segments, false, screen.get(), itemScale.getFloat(), cameraDistance(feet));
            ctx.pose().popMatrix();
        }
    }

    /**
     * One line of segments centred on {@code at}, sized by {@link #distanceScale} for a tag {@code distance} blocks
     * from the camera; with {@code badge}, the IRC moon goes in a square before the text and counts in the width.
     * Leaves the tag's matrix pushed, for the caller to draw more at the same size and pop; returns the line's top.
     */
    private float drawText(GuiGraphicsExtractor ctx, List<Segment> segments, boolean badge, Vector3f at, float tagScale, double distance) {
        int textHeight = Manager.FONT.height();
        int badgeWidth = badge ? textHeight + BADGE_GAP : 0;
        int textWidth = badgeWidth;
        for (Segment s : segments) textWidth += Manager.FONT.width(s.text());
        float size = distanceScale(distance, tagScale, MC.options.fov().get()) * BLOCKS_PER_TEXT_PIXEL
                * WorldToScreen.guiUnitsPerBlock(Math.max(MIN_DEPTH, at.z));

        ctx.pose().pushMatrix();
        ctx.pose().translate(at.x, at.y);
        ctx.pose().scale(size, size);
        float left = -textWidth / 2f;
        float top = -textHeight;
        if (background.get()) {
            ctx.fill((int) Math.floor(left - PADDING), (int) Math.floor(top - PADDING),
                    (int) Math.ceil(-left + PADDING), PADDING, backgroundColor.get().getRGB());
        }
        float x = left;
        if (badge) {
            // blit takes whole units; the translate keeps the moon on the text's fractional left edge.
            ctx.pose().pushMatrix();
            ctx.pose().translate(x, top);
            ctx.blit(RenderPipelines.GUI_TEXTURED, IrcBadge.MOON, 0, 0, 0f, 0f, textHeight, textHeight,
                    IrcBadge.MOON_SIZE, IrcBadge.MOON_SIZE, IrcBadge.MOON_SIZE, IrcBadge.MOON_SIZE, 0xFFFFFFFF);
            ctx.pose().popMatrix();
            x += badgeWidth;
        }
        if (glow.get()) {
            float glowX = x;
            for (Segment s : segments) {
                int rgb = (glowCustom.get() ? glowColor.getRGB() : s.color()) & 0xFFFFFF;
                int alpha = Math.round((s.color() >>> 24) * glowStrength.getFloat() / 100f);
                Manager.FONT.drawGlow(ctx, s.text(), glowX, top, alpha << 24 | rgb, glowRadius.getFloat());
                glowX += Manager.FONT.width(s.text());
            }
        }
        for (Segment s : segments) {
            Manager.FONT.draw(ctx, s.text(), x, top, s.color(), true);
            x += Manager.FONT.width(s.text());
        }
        return top;
    }

    /**
     * Mio's NameTags scale, in vanilla tag sizes: the vanilla size (at most) within 10 / {@code scale} blocks, so a
     * near tag shrinks as it goes; past that it grows with the distance and keeps its size on screen. A FOV over 110
     * makes it bigger.
     */
    static float distanceScale(double distance, float scale, int fov) {
        double fovFactor = Math.max(1.0, fov / 110.0);
        if (distance <= 10.0 / scale) return (float) (Math.min(1.0, scale) * fovFactor);
        return (float) (distance * scale * 0.1 * fovFactor);
    }

    private static double cameraDistance(Vec3 feet) {
        return MC.gameRenderer.mainCamera().position().distanceTo(feet);
    }

    /** {@code at} is (x, y) in GUI units with z = view depth. */
    private void drawTag(GuiGraphicsExtractor ctx, Player player, Vector3f at, double distance) {
        float top = drawText(ctx, segments(player), IRC.showsLogo(player.getUUID()), at, scale.getFloat(), distance);
        if (items.get()) drawItems(ctx, player, top - PADDING - 2);
        ctx.pose().popMatrix();
    }

    private List<Segment> segments(Player player) {
        List<Segment> out = new ArrayList<>();
        boolean friend = Manager.FRIEND.contains(player.getGameProfile().name());
        out.add(new Segment(player.getName().getString(), (friend ? friendColor : nameColor).get().getRGB()));
        if (ping.get()) {
            PlayerInfo info = MC.getConnection() == null ? null : MC.getConnection().getPlayerInfo(player.getUUID());
            if (info != null) out.add(new Segment(" " + info.getLatency() + "ms", 0xFFAAAAAA));
        }
        if (health.get()) {
            float hp = player.getHealth() + player.getAbsorptionAmount();
            out.add(new Segment(" " + Math.round(hp), healthColor(player.getHealth() / player.getMaxHealth())));
        }
        if (distance.get()) {
            out.add(new Segment(" " + Math.round(MC.player.distanceTo(player)) + "m", 0xFFAAAAAA));
        }
        if (pops.get()) {
            int count = PopTracker.pops(player);
            if (count > 0) out.add(new Segment(" -" + count, popColor(count)));
        }
        return out;
    }

    /** Main hand, armor top to bottom, off hand; empty slots are skipped. */
    private void drawItems(GuiGraphicsExtractor ctx, Player player, float bottom) {
        List<ItemStack> stacks = new ArrayList<>();
        stacks.add(player.getMainHandItem());
        for (EquipmentSlot slot : ARMOR) stacks.add(player.getItemBySlot(slot));
        stacks.add(player.getOffhandItem());
        stacks.removeIf(ItemStack::isEmpty);
        if (stacks.isEmpty()) return;

        int x = -stacks.size() * ITEM_SIZE / 2;
        int y = (int) Math.floor(bottom) - ITEM_SIZE;
        for (ItemStack stack : stacks) {
            ctx.item(stack, x, y);
            ctx.itemDecorations(MC.font, stack, x, y);
            x += ITEM_SIZE;
        }
    }

    /** Green at full health down to red when nearly dead. */
    private static int healthColor(float fraction) {
        float f = Math.max(0f, Math.min(1f, fraction));
        return Color.HSBtoRGB(f / 3f, 0.9f, 1f);
    }

    /** Yellow for the first pop, down to red by the fifth. */
    private static int popColor(int count) {
        float f = Math.max(0f, Math.min(1f, (count - 1) / 4f));
        return Color.HSBtoRGB((1f - f) / 6f, 0.9f, 1f);
    }

    /** Hides the vanilla player nametag while this module draws its own. */
    public static boolean replacesVanilla() {
        return INSTANCE != null && INSTANCE.isEnabled();
    }

    private record Segment(String text, int color) {}
}
